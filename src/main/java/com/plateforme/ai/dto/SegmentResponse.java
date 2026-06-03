package com.plateforme.ai.dto;

import java.util.List;
import java.util.UUID;

public record SegmentResponse(
        UUID id,
        int seqNumber,
        Long startTimeMs,
        Long endTimeMs,
        String transcript,
        String backgroundDesc,
        String imagePrompt,
        String textOverlay,
        String audioDesc,
        List<AudioSuggestion> audioSuggestions,
        String effectsDesc,
        List<String> capCutEffects,
        List<String> resources,
        String intention,
        String transitionToNext,
        List<String> generatedImages,
        String generatedVideoUrl,
        boolean videoGenerating,
        String videoGenerationError,
        Integer videoDurationSeconds
) {
}
