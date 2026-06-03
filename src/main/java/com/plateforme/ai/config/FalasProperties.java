package com.plateforme.ai.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "falas")
public record FalasProperties(
        String queueBaseUrl,
        String modelPath,
        String apiKey
) {
    public FalasProperties {
        queueBaseUrl = blankToDefault(queueBaseUrl, "https://queue.fal.run");
        modelPath = blankToDefault(modelPath, "fal-ai/minimax/hailuo-2.3/standard/text-to-video");
        apiKey = blankToEmpty(apiKey);
    }

    public String submitUrl() {
        return queueBaseUrl + "/" + modelPath;
    }

    private static String blankToEmpty(String s) {
        return s == null ? "" : s.trim();
    }

    private static String blankToDefault(String s, String def) {
        return s == null || s.isBlank() ? def : s.trim();
    }
}
