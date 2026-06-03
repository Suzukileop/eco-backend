package com.plateforme.ai.dto;

import jakarta.validation.constraints.NotBlank;

public record AnalyzeUrlRequest(
        @NotBlank(message = "videoUrl est requis")
        String videoUrl
) {
}
