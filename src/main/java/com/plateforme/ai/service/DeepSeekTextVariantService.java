package com.plateforme.ai.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.plateforme.ai.exception.AnalysisParseException;
import com.plateforme.ai.util.GrokJsonRepair;
import com.plateforme.ecosystem.config.DeepSeekProperties;
import com.plateforme.shared.exception.BusinessException;
import com.plateforme.shared.exception.ServiceUnavailableException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class DeepSeekTextVariantService {

    private final DeepSeekProperties deepSeekProperties;
    private final WebClient deepSeekWebClient;
    private final ObjectMapper objectMapper;

    public List<String> generateVariants(String globalText, String theme, int variantCount) {
        if (globalText == null || globalText.isBlank()) {
            throw new BusinessException("GLOBAL_TEXT_EMPTY", "Aucun texte global à varier");
        }
        String apiKey = deepSeekProperties.apiKey();
        if (apiKey == null || apiKey.isBlank()) {
            throw new ServiceUnavailableException(
                    "DeepSeek API non configurée (DEEPSEEK_API_KEY)");
        }

        String userPrompt = buildUserPrompt(globalText, theme, variantCount);
        String rawContent = callDeepSeek(userPrompt, variantCount);
        return parseVariants(rawContent, variantCount);
    }

    private String buildUserPrompt(String globalText, String theme, int variantCount) {
        String themeBlock = theme != null && !theme.isBlank()
                ? "Thème / angle créatif demandé : \"" + theme.trim() + "\".\n"
                  + "Chaque variante doit respecter ce thème tout en restant fidèle au message d'origine.\n"
                : "Aucun thème spécifique : propose des reformulations créatives du même message.\n";

        return """
                Tu es un expert en copywriting viral pour les réseaux sociaux (TikTok, Reels, Shorts).

                Voici le texte global extrait d'une vidéo (toutes les séquences concaténées) :
                ---
                %s
                ---

                %s
                Génère exactement %d variantes de texte à l'écran, chacune distincte, percutante,
                sans guillemets superflus autour du texte final. Garde un ton adapté au contenu source.

                Réponds UNIQUEMENT en JSON avec cette structure :
                {
                  "variants": [
                    "Première variante complète",
                    "Deuxième variante complète"
                  ]
                }
                """.formatted(globalText.trim(), themeBlock, variantCount);
    }

    private String callDeepSeek(String userPrompt, int variantCount) {
        ArrayNode messages = objectMapper.createArrayNode();
        messages.add(objectMapper.createObjectNode()
                .put("role", "system")
                .put("content", "Tu génères des variantes de texte pour vidéos virales. Réponds uniquement en JSON valide."));
        messages.add(objectMapper.createObjectNode()
                .put("role", "user")
                .put("content", userPrompt));

        ObjectNode body = objectMapper.createObjectNode();
        body.set("messages", messages);
        body.put("model", deepSeekProperties.model() != null ? deepSeekProperties.model() : "deepseek-chat");
        int maxTokens = Math.max(512, Math.min(4096, variantCount * 350 + 256));
        body.put("max_tokens", maxTokens);
        body.put("temperature", deepSeekProperties.temperature() > 0
                ? deepSeekProperties.temperature()
                : 0.85);

        String url = deepSeekProperties.apiUrl() != null && !deepSeekProperties.apiUrl().isBlank()
                ? deepSeekProperties.apiUrl()
                : "https://api.deepseek.com/chat/completions";

        Exception last = null;
        for (int attempt = 1; attempt <= 3; attempt++) {
            try {
                String raw = deepSeekWebClient.post()
                        .uri(url)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + deepSeekProperties.apiKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .bodyValue(body)
                        .retrieve()
                        .bodyToMono(String.class)
                        .timeout(Duration.ofSeconds(60))
                        .block();

                JsonNode content = objectMapper.readTree(raw)
                        .path("choices").path(0).path("message").path("content");
                if (content.isMissingNode() || content.asText().isBlank()) {
                    throw new IllegalStateException("Réponse DeepSeek vide");
                }
                return content.asText().trim();
            } catch (WebClientResponseException e) {
                last = e;
                log.warn("DeepSeek variantes tentative {} — HTTP {} : {}",
                        attempt, e.getStatusCode().value(), e.getMessage());
                sleepBackoff(attempt);
            } catch (Exception e) {
                last = e;
                log.warn("DeepSeek variantes tentative {} : {}", attempt, e.getMessage());
                sleepBackoff(attempt);
            }
        }
        log.error("DeepSeek variantes indisponible : {}", last != null ? last.getMessage() : "unknown");
        throw new ServiceUnavailableException("Impossible de générer les variantes de texte (DeepSeek)");
    }

    private List<String> parseVariants(String rawContent, int expectedCount) {
        String json = GrokJsonRepair.extractJsonPayload(rawContent);
        String repaired = GrokJsonRepair.repairIfTruncated(json);
        try {
            JsonNode variantsNode = objectMapper.readTree(repaired).path("variants");
            if (!variantsNode.isArray() || variantsNode.isEmpty()) {
                throw new IllegalStateException("JSON sans tableau variants");
            }
            List<String> result = new ArrayList<>();
            for (JsonNode node : variantsNode) {
                String text = node.asText().trim();
                if (!text.isBlank()) {
                    result.add(text);
                }
            }
            if (result.isEmpty()) {
                throw new IllegalStateException("Aucune variante exploitable");
            }
            if (result.size() < expectedCount) {
                log.warn("DeepSeek a renvoyé {} variantes sur {} demandées", result.size(), expectedCount);
            }
            return result;
        } catch (AnalysisParseException e) {
            throw e;
        } catch (Exception e) {
            throw new AnalysisParseException("Impossible de parser les variantes DeepSeek", e);
        }
    }

    private static void sleepBackoff(int attempt) {
        try {
            Thread.sleep((long) Math.pow(2, attempt - 1) * 1000L);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            throw new ServiceUnavailableException("Génération variantes interrompue");
        }
    }
}
