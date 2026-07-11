package com.plateforme.ai.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.plateforme.ai.config.NanoBananaProperties;
import com.plateforme.ai.repository.VideoSegmentRepository;
import com.plateforme.ecosystem.storage.StorageService;
import com.plateforme.shared.exception.BusinessException;
import com.plateforme.shared.exception.ServiceUnavailableException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import org.springframework.web.util.UriComponentsBuilder;

import java.io.ByteArrayInputStream;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

@Service
@RequiredArgsConstructor
@Slf4j
public class NanaBananaImageService {

    private static final String[] STYLE_SUFFIXES = {
            ". Style: photorealistic, high detail, social media background.",
            ". Style: cinematic, dark mood, dramatic lighting.",
            ". Style: vibrant, energetic colors, modern look.",
            ". Style: minimalist, clean composition, soft gradients.",
            ". Style: bold contrast, editorial look, premium aesthetic."
    };

    private final NanoBananaProperties nanoBananaProperties;
    private final WebClient aiWebClient;
    private final ObjectMapper objectMapper;
    private final StorageService storageService;
    private final VideoSegmentRepository videoSegmentRepository;

    public List<String> generateImages(UUID segmentId, String imagePrompt) {
        return generateImages(segmentId, imagePrompt, 3);
    }

    public List<String> generateImages(UUID segmentId, String imagePrompt, int imageCount) {
        return generateImages(segmentId, imagePrompt, "9:16", imageCount, true, 0L);
    }

    /**
     * Génère des images pour un segment (Nano Banana → stockage R2).
     *
     * @param aspectRatio ratio image (ex. 9:16)
     * @param imageCount  nombre d'images (1–5)
     * @param useStyleSuffixes ajoute des suffixes de style (pipeline analyse / régénération)
     * @param storageKeyBatch identifiant de lot pour clés R2 uniques (append galerie)
     */
    public List<String> generateImages(
            UUID segmentId,
            String imagePrompt,
            String aspectRatio,
            int imageCount,
            boolean useStyleSuffixes,
            long storageKeyBatch
    ) {
        if (imagePrompt == null || imagePrompt.isBlank()) {
            throw new BusinessException("IMAGE_PROMPT_REQUIRED", "Prompt image manquant pour ce segment");
        }
        if (!ImageGenerationFormats.isSupported(aspectRatio)) {
            throw new BusinessException("INVALID_IMAGE_FORMAT",
                    "Format image non supporté : " + aspectRatio);
        }
        if (imageCount < 1 || imageCount > 5) {
            throw new BusinessException("INVALID_IMAGE_COUNT", "Nombre d'images autorisé : 1 à 5");
        }
        if (nanoBananaProperties.apiKey() == null || nanoBananaProperties.apiKey().isBlank()) {
            throw new ServiceUnavailableException("Nano Banana API non configurée (NANO_BANANA_API_KEY)");
        }

        UUID analysisId = videoSegmentRepository.findAnalysisIdBySegmentId(segmentId)
                .orElseThrow(() -> new BusinessException("SEGMENT_NOT_FOUND",
                        "Segment introuvable : " + segmentId));

        long batch = storageKeyBatch > 0 ? storageKeyBatch : System.currentTimeMillis();

        List<CompletableFuture<String>> futures = new ArrayList<>();
        for (int i = 0; i < imageCount; i++) {
            final int index = i + 1;
            final String styleSuffix = useStyleSuffixes
                    ? STYLE_SUFFIXES[i % STYLE_SUFFIXES.length]
                    : ". High quality, detailed background for social video.";
            final String prompt = imagePrompt.trim() + styleSuffix;
            futures.add(CompletableFuture.supplyAsync(() ->
                    generateSingleImage(analysisId, segmentId, batch, index, prompt, aspectRatio)));
        }

        List<String> urls = new ArrayList<>();
        for (CompletableFuture<String> future : futures) {
            try {
                String url = future.join();
                if (url != null && !url.isBlank()) {
                    urls.add(url);
                }
            } catch (Exception e) {
                log.error("Génération image segment {} échouée : {}", segmentId, e.getMessage());
            }
        }
        return urls;
    }

    private String generateSingleImage(
            UUID analysisId,
            UUID segmentId,
            long batch,
            int index,
            String prompt,
            String aspectRatio
    ) {
        for (int attempt = 1; attempt <= 3; attempt++) {
            try {
                byte[] pngBytes = callNanoBanana(prompt, aspectRatio);
                String key = "generated/" + analysisId + "/" + segmentId + "/img_" + batch + "_" + index + ".png";
                return storageService.uploadPublicFile(
                        key, new ByteArrayInputStream(pngBytes), pngBytes.length, "image/png");
            } catch (Exception e) {
                String detail = e.getMessage();
                if (e instanceof WebClientResponseException wce) {
                    detail = truncate(wce.getResponseBodyAsString(), 500);
                    if (detail == null || detail.isBlank()) {
                        detail = wce.getMessage();
                    }
                }
                log.warn("Nano Banana tentative {} segment {} img {} : {}",
                        attempt, segmentId, index, detail);
                if (attempt < 3) {
                    sleepBackoff(attempt);
                }
            }
        }
        log.error("Nano Banana : échec définitif segment {} image {}", segmentId, index);
        return null;
    }

    private byte[] callNanoBanana(String prompt, String aspectRatio) throws Exception {
        ObjectNode part = objectMapper.createObjectNode();
        part.put("text", prompt);
        ArrayNode parts = objectMapper.createArrayNode();
        parts.add(part);
        ObjectNode content = objectMapper.createObjectNode();
        content.put("role", "user");
        content.set("parts", parts);
        ArrayNode contents = objectMapper.createArrayNode();
        contents.add(content);

        ObjectNode generationConfig = objectMapper.createObjectNode();
        ArrayNode modalities = objectMapper.createArrayNode();
        modalities.add("TEXT");
        modalities.add("IMAGE");
        generationConfig.set("responseModalities", modalities);

        ObjectNode imageConfig = objectMapper.createObjectNode();
        imageConfig.put("aspectRatio", aspectRatio);
        generationConfig.set("imageConfig", imageConfig);

        ObjectNode body = objectMapper.createObjectNode();
        body.set("contents", contents);
        body.set("generationConfig", generationConfig);

        String uri = UriComponentsBuilder.fromUriString(nanoBananaProperties.apiUrl())
                .queryParam("key", nanoBananaProperties.apiKey())
                .toUriString();

        String raw = aiWebClient.post()
                .uri(uri)
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(body)
                .retrieve()
                .bodyToMono(String.class)
                .timeout(Duration.ofSeconds(60))
                .block();

        JsonNode root = objectMapper.readTree(raw);
        JsonNode partsNode = root.path("candidates").path(0).path("content").path("parts");
        if (partsNode.isArray()) {
            for (JsonNode responsePart : partsNode) {
                JsonNode dataNode = responsePart.path("inlineData").path("data");
                if (dataNode.isMissingNode()) {
                    dataNode = responsePart.path("inline_data").path("data");
                }
                if (!dataNode.isMissingNode() && !dataNode.asText().isBlank()) {
                    return Base64.getDecoder().decode(dataNode.asText());
                }
            }
        }
        throw new IllegalStateException("Réponse Nano Banana sans image inline");
    }

    private static String truncate(String s, int max) {
        if (s == null || s.length() <= max) {
            return s;
        }
        return s.substring(0, max) + "…";
    }

    private static void sleepBackoff(int attempt) {
        try {
            Thread.sleep((long) Math.pow(2, attempt - 1) * 1000L);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            throw new ServiceUnavailableException("Génération image interrompue");
        }
    }
}
