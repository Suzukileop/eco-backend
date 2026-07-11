package com.plateforme.ai.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record GenerateSegmentImagesRequest(
        @NotBlank
        @Size(max = 4000)
        String prompt,
        @NotBlank
        String aspectRatio,
        @NotNull
        @Min(1)
        @Max(5)
        Integer imageCount
) {
}
