package com.plateforme.ai.service;

import com.plateforme.ai.entity.AnalysisStatus;
import com.plateforme.ai.entity.ProcessingStage;
import com.plateforme.ai.entity.VideoAnalysis;
import com.plateforme.ai.repository.VideoAnalysisRepository;
import com.plateforme.credits.service.CreditService;
import com.plateforme.shared.exception.BusinessException;
import com.plateforme.shared.service.NotificationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class VideoAnalysisProgressService {

    private static final int BASE_ANALYSIS_COST = 10;

    private final VideoAnalysisRepository videoAnalysisRepository;
    private final CreditService creditService;
    private final NotificationService notificationService;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void updateStage(UUID analysisId, AnalysisStatus status, ProcessingStage stage) {
        VideoAnalysis analysis = videoAnalysisRepository.findById(analysisId)
                .orElseThrow(() -> new BusinessException("ANALYSIS_NOT_FOUND",
                        "Analyse introuvable : " + analysisId));
        analysis.setStatus(status);
        analysis.setProcessingStage(stage);
        videoAnalysisRepository.saveAndFlush(analysis);
        log.debug("Analyse {} → status={} stage={}", analysisId, status, stage);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void markDone(UUID analysisId, String transcription, String globalText, int segmentsCount,
                         long processingMs, int creditsUsed) {
        VideoAnalysis analysis = videoAnalysisRepository.findById(analysisId)
                .orElseThrow(() -> new BusinessException("ANALYSIS_NOT_FOUND",
                        "Analyse introuvable : " + analysisId));
        analysis.setStatus(AnalysisStatus.DONE);
        analysis.setProcessingStage(null);
        analysis.setTranscription(transcription);
        analysis.setGlobalText(globalText);
        analysis.setSegmentsCount(segmentsCount);
        analysis.setProcessingMs(processingMs);
        analysis.setCreditsUsed(creditsUsed);
        analysis.setErrorMessage(null);
        videoAnalysisRepository.saveAndFlush(analysis);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void updateSegmentsCount(UUID analysisId, int segmentsCount) {
        videoAnalysisRepository.findById(analysisId).ifPresent(a -> {
            a.setSegmentsCount(segmentsCount);
            videoAnalysisRepository.saveAndFlush(a);
        });
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void markFailed(UUID analysisId, UUID userId, String errorMessage) {
        VideoAnalysis analysis = videoAnalysisRepository.findById(analysisId)
                .orElseThrow(() -> new BusinessException("ANALYSIS_NOT_FOUND",
                        "Analyse introuvable : " + analysisId));
        analysis.setStatus(AnalysisStatus.FAILED);
        analysis.setProcessingStage(null);
        analysis.setErrorMessage(errorMessage);
        videoAnalysisRepository.saveAndFlush(analysis);

        creditService.refund(userId, BASE_ANALYSIS_COST, "Remboursement analyse échouée", analysisId);
        notificationService.createAndSend(
                userId,
                "ANALYSIS_FAILED",
                "Analyse échouée",
                "❌ Analyse échouée. Vos crédits ont été remboursés.",
                "BOTH",
                analysisId
        );
    }
}
