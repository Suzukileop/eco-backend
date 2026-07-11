package com.plateforme.ai.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;

public record AnalyzeUrlRequest(
        @NotBlank(message = "videoUrl est requis")
        String videoUrl,
        @Min(1)
        @Max(5)
        Integer imagesPerSegment
) {
}
