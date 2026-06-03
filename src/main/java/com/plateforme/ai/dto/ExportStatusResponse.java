package com.plateforme.ai.dto;

public record ExportStatusResponse(
        String status,
        String exportUrl,
        int progress,
        String jobId
) {}
