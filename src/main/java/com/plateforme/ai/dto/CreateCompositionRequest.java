package com.plateforme.ai.dto;

import jakarta.validation.constraints.NotNull;

public record CreateCompositionRequest(
        @NotNull String analysisId,
        String title,
        String format
) {}
