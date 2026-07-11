package com.plateforme.ai.service;

import com.plateforme.ai.entity.VideoSegment;
import com.plateforme.ai.repository.VideoSegmentRepository;
import com.plateforme.credits.service.CreditService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class VideoSegmentVideoAsyncProcessor {

    private static final int VIDEO_BG_COST = 20;

    private final VideoSegmentRepository videoSegmentRepository;
    private final MiniMaxVideoService miniMaxVideoService;
    private final CreditService creditService;

    @Async("aiExecutor")
    @Transactional
    public void processVideoGenerationAsync(UUID segmentId, UUID userId, int durationSeconds, String videoPrompt, String aspectRatio) {
        VideoSegment segment = videoSegmentRepository.findById(segmentId).orElse(null);
        if (segment == null) {
            log.warn("Génération vidéo : segment {} introuvable", segmentId);
            return;
        }

        String effectivePrompt = (videoPrompt != null && !videoPrompt.isBlank())
                ? videoPrompt
                : segment.getImagePrompt();

        try {
            String videoUrl = miniMaxVideoService.generateVideo(
                    segmentId, effectivePrompt, durationSeconds, aspectRatio);
            segment.setGeneratedVideoUrl(videoUrl);
            segment.setVideoGenerating(false);
            segment.setVideoGenerationError(null);
            videoSegmentRepository.save(segment);
            log.info("Génération vidéo terminée segment={}", segmentId);
        } catch (Exception e) {
            log.error("Génération vidéo échouée segment={} : {}", segmentId, e.getMessage(), e);
            creditService.refund(userId, VIDEO_BG_COST, "Refund fond vidéo échoué", segmentId);
            segment.setVideoGenerating(false);
            segment.setVideoGenerationError(
                    e.getMessage() != null ? e.getMessage() : "Erreur inconnue");
            videoSegmentRepository.save(segment);
        }
    }
}
