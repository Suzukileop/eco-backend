package com.plateforme.ai.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

@JsonIgnoreProperties(ignoreUnknown = true)
public record AudioSuggestion(
        String title,
        String source,
        String url,
        String description
) {
}
