package com.plateforme.ai.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

public record GenerateTextVariantsRequest(
        @NotNull
        @Min(1)
        @Max(20)
        Integer variantCount,
        String theme
) {
}
