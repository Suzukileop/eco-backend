package com.plateforme.ai.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "nano-banana")
public record NanoBananaProperties(
        String apiUrl,
        String apiKey
) {
    public NanoBananaProperties {
        apiUrl = blankToDefault(apiUrl,
                "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash-image:generateContent");
        apiKey = blankToEmpty(apiKey);
    }

    private static String blankToEmpty(String s) {
        return s == null ? "" : s.trim();
    }

    private static String blankToDefault(String s, String def) {
        return s == null || s.isBlank() ? def : s.trim();
    }
}
