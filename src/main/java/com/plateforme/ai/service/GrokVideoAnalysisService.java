package com.plateforme.ai.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.plateforme.ai.config.GrokProperties;
import com.plateforme.ai.dto.GrokAnalysisResult;
import com.plateforme.ai.dto.GrokVideoInput;
import com.plateforme.ai.exception.AnalysisParseException;
import com.plateforme.ai.util.GrokJsonRepair;
import com.plateforme.shared.exception.ServiceUnavailableException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;

import java.time.Duration;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class GrokVideoAnalysisService {

    static final String PROMPT_SYSTEM = """
            Tu es un expert en analyse de contenu vidéo viral pour les réseaux sociaux.
            Tu décomposes des vidéos plan par plan avec une précision professionnelle.
            Tu génères également des prompts d'image précis en anglais pour chaque fond identifié.
            Réponds toujours en JSON structuré selon le format demandé.""";

    static final String PROMPT_USER = """
            Je vais te soumettre une vidéo. Je souhaite que tu réalises une décomposition
            textuelle exhaustive par séquence (plan par plan) afin que je puisse comprendre
            comment la reproduire. Pour chaque séquence identifiée (notée [S1], [S2], etc.),
            merci de détailler les composants suivants :

            1. Fond (Background) : Nature de l'image ou de la vidéo (couleurs, ambiance, mouvement).
            2. Texte : Transcription exacte des mots affichés, emplacement à l'écran et style visuel.
            3. Audio : Description courte de la piste sonore (voix off, musique, bruitages).
               Puis propose exactement 8 pistes instrumentales (pas plus), sources variées
               (Pixabay, YouTube Audio Library, Mixkit, Uppbeat, Free Music Archive).
               Chaque piste : title, source, url (lien court), description (max 12 mots).
            4. Effets & Éléments : Filtres, animations d'objets, couches graphiques superposées.
            5. Analyse & Outils : intention du segment + tools_resources (max 3 entrées courtes,
               ex. "Pexels: night city").
            6. Transition : Passage entre deux séquences [S1 -> S2]. Type d'effet (cut, fondu,
               zoom, glitch, etc.).

            Consigne importante : Ne fais pas un résumé global. Je veux une structure de type
            'Timeline' où chaque changement visuel majeur est traité comme une nouvelle section.
            Sois concis : réponse JSON compacte, pas de prose hors JSON.

            IMPORTANT : Pour chaque séquence, génère aussi un champ 'image_prompt' contenant
            un prompt en anglais pour générer le fond avec une IA image.
            Format du image_prompt : 'Photorealistic background image for social media video.
            {description du fond en anglais}. Style: modern, high quality. No text, no people.'

            Réponds UNIQUEMENT en JSON avec cette structure :
            {
              "sequences": [
                {
                  "id": "S1",
                  "start_estimate": "0:00",
                  "end_estimate": "0:03",
                  "background": "...",
                  "image_prompt": "Photorealistic background...",
                  "text": "...",
                  "text_position": "...",
                  "text_style": "...",
                  "audio": "Description courte de la piste sonore du segment",
                  "audio_suggestions": [
                    {
                      "title": "Dark Motivational Piano",
                      "source": "Pixabay",
                      "url": "https://pixabay.com/music/search/motivational%20piano/",
                      "description": "Instrumental, sans voix, ambiance sombre"
                    }
                  ],
                  "effects": ["..."],
                  "capcut_effects": ["..."],
                  "tools_resources": ["Pexels", "YouTube : recherche ..."],
                  "intention": "...",
                  "transition_to_next": "..."
                }
              ],
              "total_sequences": 0,
              "video_style": "...",
              "overall_tone": "..."
            }""";

    private final GrokProperties grokProperties;
    private final WebClient aiWebClient;
    private final ObjectMapper objectMapper;

    public GrokAnalysisResult analyzeVideo(UUID analysisId, GrokVideoInput input) {
        if (grokProperties.apiKey() == null || grokProperties.apiKey().isBlank()) {
            throw new ServiceUnavailableException("Grok API non configurée (GROK_API_KEY)");
        }

        ObjectNode body = buildRequestBody(input);
        String rawContent = callWithRetry(body, analysisId);
        return parseResult(rawContent);
    }

    private ObjectNode buildRequestBody(GrokVideoInput input) {
        ArrayNode userContent = objectMapper.createArrayNode();

        if (input.usesFrames()) {
            for (String frameUri : input.frameDataUris()) {
                ObjectNode imagePart = objectMapper.createObjectNode();
                imagePart.put("type", "image_url");
                ObjectNode imageUrl = objectMapper.createObjectNode();
                imageUrl.put("url", frameUri);
                imageUrl.put("detail", "high");
                imagePart.set("image_url", imageUrl);
                userContent.add(imagePart);
            }
            ObjectNode textIntro = objectMapper.createObjectNode();
            textIntro.put("type", "text");
            textIntro.put("text", """
                    Les images ci-dessus sont des captures extraites d'une même vidéo, \
                    dans l'ordre chronologique (de la première à la dernière frame). \
                    Analyse-les comme une seule vidéo continue.
                    """);
            userContent.add(textIntro);
        } else if (input.publicVideoUrl() != null && !input.publicVideoUrl().isBlank()) {
            ObjectNode videoPart = objectMapper.createObjectNode();
            videoPart.put("type", "video_url");
            ObjectNode videoUrl = objectMapper.createObjectNode();
            videoUrl.put("url", input.publicVideoUrl());
            videoPart.set("video_url", videoUrl);
            userContent.add(videoPart);
        }

        ObjectNode textPart = objectMapper.createObjectNode();
        textPart.put("type", "text");
        textPart.put("text", PROMPT_USER);
        userContent.add(textPart);

        ArrayNode messages = objectMapper.createArrayNode();
        messages.add(objectMapper.createObjectNode()
                .put("role", "system")
                .put("content", PROMPT_SYSTEM));
        messages.add(objectMapper.createObjectNode()
                .put("role", "user")
                .set("content", userContent));

        ObjectNode body = objectMapper.createObjectNode();
        body.put("model", grokProperties.model());
        body.set("messages", messages);
        body.put("max_tokens", grokProperties.maxTokens() > 0 ? grokProperties.maxTokens() : 8000);
        body.put("temperature", grokProperties.temperature());
        return body;
    }

    private String callWithRetry(ObjectNode body, UUID analysisId) {
        String apiKey = grokProperties.apiKey();
        String url = grokProperties.apiUrl();
        Exception last = null;

        for (int attempt = 1; attempt <= 3; attempt++) {
            try {
                String raw = aiWebClient.post()
                        .uri(url)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + apiKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .bodyValue(body)
                        .retrieve()
                        .bodyToMono(String.class)
                        .timeout(Duration.ofSeconds(180))
                        .block();

                JsonNode root = objectMapper.readTree(raw);
                JsonNode choice = root.path("choices").path(0);
                String finishReason = choice.path("finish_reason").asText("");
                if ("length".equals(finishReason)) {
                    log.warn("Grok réponse tronquée (finish_reason=length) analysisId={}", analysisId);
                }
                JsonNode content = choice.path("message").path("content");
                if (content.isMissingNode() || content.asText().isBlank()) {
                    throw new IllegalStateException("Réponse Grok vide");
                }
                return content.asText().trim();
            } catch (WebClientResponseException e) {
                last = e;
                HttpStatusCode status = e.getStatusCode();
                String errBody = truncate(e.getResponseBodyAsString(), 800);
                log.error("Grok HTTP {} analysisId={} model={} body={}",
                        status.value(), analysisId, body.path("model").asText(), errBody);

                if (attempt < 3 && (status.value() == 429 || status.is5xxServerError())) {
                    sleepBackoff(attempt);
                    continue;
                }

                String detail = errBody != null && !errBody.isBlank()
                        ? errBody
                        : e.getMessage();
                throw new ServiceUnavailableException(
                        "Grok API error " + status.value() + " : " + detail);
            } catch (Exception e) {
                last = e;
                if (attempt < 3) {
                    sleepBackoff(attempt);
                }
            }
        }

        log.error("Grok indisponible après 3 tentatives analysisId={}", analysisId);
        throw new ServiceUnavailableException(
                "Grok API indisponible après 3 tentatives: " + (last != null ? last.getMessage() : "unknown"));
    }

    private static String truncate(String s, int max) {
        if (s == null || s.length() <= max) {
            return s;
        }
        return s.substring(0, max) + "…";
    }

    private GrokAnalysisResult parseResult(String rawContent) {
        String json = GrokJsonRepair.extractJsonPayload(rawContent);
        try {
            return objectMapper.readValue(json, GrokAnalysisResult.class);
        } catch (Exception firstError) {
            String repaired = GrokJsonRepair.repairIfTruncated(json);
            if (!repaired.equals(json)) {
                try {
                    log.warn("JSON Grok réparé après troncature ({} → {} car.)",
                            json.length(), repaired.length());
                    return objectMapper.readValue(repaired, GrokAnalysisResult.class);
                } catch (Exception repairError) {
                    firstError.addSuppressed(repairError);
                }
            }
            log.error("Échec parse JSON Grok — raw content (truncated): {}",
                    rawContent.length() > 2000 ? rawContent.substring(0, 2000) + "…" : rawContent);
            throw new AnalysisParseException("Impossible de parser la réponse Grok en JSON", firstError);
        }
    }

    private static void sleepBackoff(int attempt) {
        try {
            long delayMs = (long) Math.pow(2, attempt) * 1000L;
            Thread.sleep(delayMs);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            throw new ServiceUnavailableException("Analyse Grok interrompue");
        }
    }
}
