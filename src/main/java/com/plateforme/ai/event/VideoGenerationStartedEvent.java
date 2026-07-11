package com.plateforme.ai.event;

import java.util.UUID;

public record VideoGenerationStartedEvent(UUID segmentId, UUID userId, int durationSeconds, String videoPrompt, String aspectRatio) {
}
