package com.plateforme.ai.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record GenerateVideoRequest(
        @NotNull
        @Min(3)
        @Max(15)
        Integer durationSeconds,

        @Size(max = 1000)
        String videoPrompt,

        @Size(max = 10)
        String aspectRatio
) {
}
