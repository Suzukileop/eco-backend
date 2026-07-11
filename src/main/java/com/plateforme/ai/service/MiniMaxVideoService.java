package com.plateforme.ai.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.plateforme.ai.config.FalasProperties;
import com.plateforme.ai.repository.VideoSegmentRepository;
import com.plateforme.ecosystem.storage.StorageService;
import com.plateforme.shared.exception.BusinessException;
import com.plateforme.shared.exception.ServiceUnavailableException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;

import java.io.InputStream;
import java.net.URI;
import java.time.Duration;
import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class MiniMaxVideoService {

    private static final Set<Integer> ALLOWED_DURATIONS = Set.of(6, 10);

    private static int toSupportedDuration(int durationSeconds) {
        return durationSeconds <= 6 ? 6 : 10;
    }
    private static final int MAX_POLL_ATTEMPTS = 120;
    private static final long POLL_INTERVAL_MS = 3_000L;

    private final FalasProperties falasProperties;
    private final WebClient aiWebClient;
    private final ObjectMapper objectMapper;
    private final StorageService storageService;
    private final VideoSegmentRepository videoSegmentRepository;

    public String generateVideo(UUID segmentId, String promptText, int durationSeconds, String aspectRatio) {
        int supported = toSupportedDuration(durationSeconds);
        if (!ALLOWED_DURATIONS.contains(supported)) {
            throw new BusinessException("INVALID_VIDEO_DURATION", "Durée vidéo autorisée : 6 ou 10 secondes");
        }
        if (promptText == null || promptText.isBlank()) {
            throw new BusinessException("IMAGE_PROMPT_REQUIRED", "Prompt manquant pour ce segment");
        }
        if (falasProperties.apiKey() == null || falasProperties.apiKey().isBlank()) {
            throw new ServiceUnavailableException("fal.ai API non configurée (FALAS_API_KEY)");
        }

        UUID analysisId = videoSegmentRepository.findAnalysisIdBySegmentId(segmentId)
                .orElseThrow(() -> new BusinessException("SEGMENT_NOT_FOUND",
                        "Segment introuvable : " + segmentId));

        String resolvedAspectRatio = (aspectRatio != null && !aspectRatio.isBlank()) ? aspectRatio : "9:16";
        String tempUrl = callFalQueue(promptText, supported, resolvedAspectRatio);
        return downloadAndUploadToR2(analysisId, segmentId, tempUrl);
    }

    private String callFalQueue(String videoPrompt, int durationSeconds, String aspectRatio) {
        FalQueueHandle handle = submitQueueRequest(videoPrompt, durationSeconds, aspectRatio);
        waitUntilCompleted(handle);
        return fetchResultVideoUrl(handle);
    }

    private FalQueueHandle submitQueueRequest(String videoPrompt, int durationSeconds, String aspectRatio) {
        ObjectNode body = objectMapper.createObjectNode();
        body.put("prompt", videoPrompt);
        body.put("duration", String.valueOf(durationSeconds));
        body.put("aspect_ratio", aspectRatio);

        try {
            String raw = aiWebClient.post()
                    .uri(falasProperties.submitUrl())
                    .header(HttpHeaders.AUTHORIZATION, "Key " + falasProperties.apiKey())
                    .contentType(MediaType.APPLICATION_JSON)
                    .bodyValue(body)
                    .retrieve()
                    .bodyToMono(String.class)
                    .timeout(Duration.ofSeconds(60))
                    .block();

            JsonNode root = objectMapper.readTree(raw);
            String requestId = root.path("request_id").asText(null);
            String statusUrl = root.path("status_url").asText(null);
            String responseUrl = root.path("response_url").asText(null);
            if (requestId == null || requestId.isBlank()
                    || statusUrl == null || statusUrl.isBlank()
                    || responseUrl == null || responseUrl.isBlank()) {
                throw new IllegalStateException("Réponse fal.ai incomplète : " + raw);
            }
            log.info("fal.ai queue soumise request_id={}", requestId);
            return new FalQueueHandle(requestId, statusUrl, responseUrl);
        } catch (Exception e) {
            log.error("fal.ai soumission queue : {}", e.getMessage());
            throw new ServiceUnavailableException("Impossible de soumettre la génération vidéo fal.ai");
        }
    }

    private void waitUntilCompleted(FalQueueHandle handle) {
        for (int attempt = 1; attempt <= MAX_POLL_ATTEMPTS; attempt++) {
            try {
                String raw = aiWebClient.get()
                        .uri(handle.statusUrl())
                        .header(HttpHeaders.AUTHORIZATION, "Key " + falasProperties.apiKey())
                        .retrieve()
                        .bodyToMono(String.class)
                        .timeout(Duration.ofSeconds(30))
                        .block();

                JsonNode root = objectMapper.readTree(raw);
                String status = root.path("status").asText("");
                if ("COMPLETED".equals(status)) {
                    if (root.hasNonNull("error")) {
                        throw new IllegalStateException(root.path("error").asText("Erreur fal.ai"));
                    }
                    log.info("fal.ai request_id={} terminé (tentative {})", handle.requestId(), attempt);
                    return;
                }
                if ("FAILED".equals(status) || "CANCELLED".equals(status)) {
                    String err = root.path("error").asText("Génération fal.ai échouée");
                    throw new IllegalStateException(err);
                }
                if (attempt % 10 == 0) {
                    log.info("fal.ai request_id={} status={} (tentative {})", handle.requestId(), status, attempt);
                }
            } catch (ServiceUnavailableException | IllegalStateException e) {
                throw e;
            } catch (Exception e) {
                log.warn("fal.ai poll request_id={} tentative {} : {}",
                        handle.requestId(), attempt, e.getMessage());
            }

            sleepPollInterval();
        }
        throw new ServiceUnavailableException("Délai dépassé en attente de fal.ai");
    }

    private String fetchResultVideoUrl(FalQueueHandle handle) {
        try {
            String raw = aiWebClient.get()
                    .uri(handle.responseUrl())
                    .header(HttpHeaders.AUTHORIZATION, "Key " + falasProperties.apiKey())
                    .retrieve()
                    .bodyToMono(String.class)
                    .timeout(Duration.ofSeconds(60))
                    .block();

            JsonNode urlNode = objectMapper.readTree(raw).path("video").path("url");
            if (urlNode.isMissingNode() || urlNode.asText().isBlank()) {
                throw new IllegalStateException("Réponse fal.ai sans URL vidéo");
            }
            return urlNode.asText();
        } catch (ServiceUnavailableException e) {
            throw e;
        } catch (Exception e) {
            log.error("fal.ai récupération résultat request_id={} : {}", handle.requestId(), e.getMessage());
            throw new ServiceUnavailableException("Impossible de récupérer la vidéo fal.ai");
        }
    }

    private void sleepPollInterval() {
        try {
            Thread.sleep(POLL_INTERVAL_MS);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            throw new ServiceUnavailableException("Génération vidéo interrompue");
        }
    }

    private String downloadAndUploadToR2(UUID analysisId, UUID segmentId, String tempUrl) {
        try {
            byte[] videoBytes = aiWebClient.get()
                    .uri(URI.create(tempUrl))
                    .retrieve()
                    .bodyToMono(byte[].class)
                    .timeout(Duration.ofSeconds(120))
                    .block();

            if (videoBytes == null || videoBytes.length == 0) {
                throw new IllegalStateException("Téléchargement vidéo fal.ai vide");
            }

            String key = "generated/" + analysisId + "/" + segmentId + "/video_bg.mp4";
            try (InputStream in = new java.io.ByteArrayInputStream(videoBytes)) {
                return storageService.uploadPublicFile(key, in, videoBytes.length, "video/mp4");
            }
        } catch (Exception e) {
            log.error("Re-upload R2 vidéo segment {} : {}", segmentId, e.getMessage());
            throw new ServiceUnavailableException("Impossible de stocker la vidéo générée sur R2");
        }
    }
}
