package com.plateforme.ai.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "grok")
public record GrokProperties(
        String apiUrl,
        String apiKey,
        String model,
        int maxTokens,
        double temperature
) {
    public GrokProperties {
        apiUrl = blankToDefault(apiUrl, "https://api.x.ai/v1/chat/completions");
        apiKey = blankToEmpty(apiKey);
        model = blankToDefault(model, "grok-4");
    }

    private static String blankToEmpty(String s) {
        return s == null ? "" : s.trim();
    }

    private static String blankToDefault(String s, String def) {
        return s == null || s.isBlank() ? def : s.trim();
    }
}
