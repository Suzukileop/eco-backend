package com.plateforme.ai.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

public record GenerateVideoRequest(
        @NotNull
        @Min(6)
        @Max(10)
        Integer durationSeconds
) {
}
