package com.plateforme.ai.dto;

import com.plateforme.ai.entity.AnalysisStatus;
import com.plateforme.ai.entity.ProcessingStage;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

public record VideoAnalysisResponse(
        UUID id,
        String videoUrl,
        AnalysisStatus status,
        ProcessingStage processingStage,
        String transcription,
        String globalText,
        List<String> textVariants,
        String textVariantTheme,
        Integer segmentsCount,
        Long processingMs,
        Integer creditsUsed,
        String errorMessage,
        List<SegmentResponse> segments,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
}
