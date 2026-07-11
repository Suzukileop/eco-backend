package com.plateforme.ai.service;

import com.plateforme.ai.dto.GrokAnalysisResult;
import com.plateforme.ai.dto.GrokSequence;
import com.plateforme.ai.dto.GrokVideoInput;
import com.plateforme.ai.entity.AnalysisStatus;
import com.plateforme.ai.entity.ProcessingStage;
import com.plateforme.ai.entity.VideoAnalysis;
import com.plateforme.ai.entity.VideoSegment;
import com.plateforme.ai.repository.VideoAnalysisRepository;
import com.plateforme.ai.repository.VideoSegmentRepository;
import com.plateforme.credits.service.CreditService;
import com.plateforme.shared.service.NotificationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class VideoAnalysisAsyncProcessor {

    private static final int BASE_ANALYSIS_COST = 10;
    private static final int COST_PER_IMAGE = 3;

    private final VideoAnalysisRepository videoAnalysisRepository;
    private final VideoSegmentRepository videoSegmentRepository;
    private final VideoAnalysisProgressService progressService;
    private final VideoMediaResolver videoMediaResolver;
    private final CreditService creditService;
    private final GrokVideoAnalysisService grokVideoAnalysisService;
    private final NanaBananaImageService nanaBananaImageService;
    private final NotificationService notificationService;

    @Async("aiExecutor")
    public void processAnalysisAsync(UUID analysisId) {
        VideoAnalysis analysis = videoAnalysisRepository.findById(analysisId).orElse(null);
        if (analysis == null) {
            return;
        }

        UUID userId = analysis.getUser().getId();
        long start = System.currentTimeMillis();
        int totalCreditsImages = 0;

        try {
            progressService.updateStage(analysisId, AnalysisStatus.PROCESSING, ProcessingStage.FETCHING_MEDIA);

            GrokVideoInput grokInput = videoMediaResolver.prepareForGrok(analysis.getVideoUrl());
            log.info("Analyse {} : média prêt pour Grok (frames={}, url={})",
                    analysisId, grokInput.usesFrames(),
                    grokInput.publicVideoUrl() != null ? "public" : "n/a");

            progressService.updateStage(analysisId, AnalysisStatus.PROCESSING, ProcessingStage.GROK_ANALYSIS);

            GrokAnalysisResult grokResult =
                    grokVideoAnalysisService.analyzeVideo(analysisId, grokInput);

            progressService.updateStage(analysisId, AnalysisStatus.PROCESSING, ProcessingStage.GENERATING_IMAGES);

            List<VideoSegment> segments = new ArrayList<>();
            if (grokResult.sequences() != null) {
                for (GrokSequence seq : grokResult.sequences()) {
                    VideoSegment seg = mapSegment(analysis, seq);
                    segments.add(videoSegmentRepository.save(seg));
                }
            }
            progressService.updateSegmentsCount(analysisId, grokResult.resolvedSequenceCount());

            for (VideoSegment seg : segments) {
                if (seg.getImagePrompt() == null || seg.getImagePrompt().isBlank()) {
                    continue;
                }
                int imagesPerSegment = analysis.getImagesPerSegment() != null
                        ? analysis.getImagesPerSegment()
                        : 3;
                List<String> imageUrls = nanaBananaImageService.generateImages(
                        seg.getId(), seg.getImagePrompt(), imagesPerSegment);
                seg.setGeneratedImages(imageUrls);
                totalCreditsImages += imageUrls.size() * COST_PER_IMAGE;
                videoSegmentRepository.save(seg);
            }

            if (totalCreditsImages > 0) {
                creditService.deduct(userId, totalCreditsImages,
                        "Génération images (" + segments.size() + " séquences)", analysisId);
            }

            progressService.updateStage(analysisId, AnalysisStatus.PROCESSING, ProcessingStage.FINALIZING);

            int totalCredits = BASE_ANALYSIS_COST + totalCreditsImages;
            String globalText = VideoAnalysisService.buildGlobalText(segments);
            progressService.markDone(
                    analysisId,
                    grokResult.toFormattedText(),
                    globalText,
                    grokResult.resolvedSequenceCount(),
                    System.currentTimeMillis() - start,
                    totalCredits
            );

            notificationService.createAndSend(
                    userId,
                    "ANALYSIS_DONE",
                    "Analyse terminée",
                    "✅ Votre analyse est prête ! " + grokResult.resolvedSequenceCount() + " séquences détectées.",
                    "BOTH",
                    analysisId
            );
        } catch (Exception e) {
            log.error("Analyse {} échouée : {}", analysisId, e.getMessage(), e);
            progressService.markFailed(analysisId, userId,
                    e.getMessage() != null ? e.getMessage() : "Erreur inconnue");
        }
    }

    private VideoSegment mapSegment(VideoAnalysis analysis, GrokSequence seq) {
        VideoSegment seg = new VideoSegment();
        seg.setAnalysis(analysis);
        seg.setSeqNumber(VideoAnalysisService.parseSeqNumber(seq.id()));
        seg.setStartTimeMs(VideoAnalysisService.parseTime(seq.startEstimate()));
        seg.setEndTimeMs(VideoAnalysisService.parseTime(seq.endEstimate()));
        seg.setTranscript(seq.text());
        seg.setBackgroundDesc(seq.background());
        seg.setImagePrompt(seq.imagePrompt());
        seg.setTextOverlay(seq.text());
        seg.setAudioDesc(seq.audio());
        seg.setAudioSuggestions(seq.audioSuggestions() != null
                ? new ArrayList<>(seq.audioSuggestions())
                : new ArrayList<>());
        seg.setEffectsDesc(seq.effects() != null ? String.join(", ", seq.effects()) : null);
        seg.setCapCutEffects(seq.capCutEffects() != null ? new ArrayList<>(seq.capCutEffects()) : new ArrayList<>());
        seg.setResources(seq.toolsResources() != null ? new ArrayList<>(seq.toolsResources()) : new ArrayList<>());
        seg.setIntention(seq.intention());
        seg.setTransitionToNext(seq.transitionToNext());
        return seg;
    }
}
