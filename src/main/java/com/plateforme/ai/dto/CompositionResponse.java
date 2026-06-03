package com.plateforme.ai.dto;

public record CompositionResponse(
        String id,
        String analysisId,
        String userId,
        String title,
        Object compositionJson,
        String format,
        Double durationSeconds,
        String exportStatus,
        String exportUrl,
        String createdAt,
        String updatedAt
) {}
