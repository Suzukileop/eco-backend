package com.plateforme.ai.dto;

import jakarta.validation.constraints.NotNull;

public record SaveCompositionRequest(
        @NotNull String title,
        @NotNull Object compositionJson,
        @NotNull String format,
        @NotNull Double durationSeconds
) {}
