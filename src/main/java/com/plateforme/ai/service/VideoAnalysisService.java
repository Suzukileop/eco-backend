package com.plateforme.ai.service;

import com.plateforme.ai.dto.GenerateSegmentImagesRequest;
import com.plateforme.ai.dto.SegmentResponse;
import com.plateforme.ai.dto.VideoAnalysisResponse;
import com.plateforme.ai.entity.AnalysisStatus;
import com.plateforme.ai.entity.VideoAnalysis;
import com.plateforme.ai.event.AnalysisStartedEvent;
import com.plateforme.ai.event.VideoGenerationStartedEvent;
import com.plateforme.ai.entity.VideoSegment;
import com.plateforme.ai.repository.VideoAnalysisRepository;
import com.plateforme.ai.repository.VideoSegmentRepository;
import com.plateforme.credits.service.CreditService;
import com.plateforme.ecosystem.storage.StorageService;
import com.plateforme.shared.dto.PagedResponse;
import com.plateforme.shared.exception.BusinessException;
import com.plateforme.user.entity.User;
import com.plateforme.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
@Slf4j
public class VideoAnalysisService {

    private static final int BASE_ANALYSIS_COST = 10;
    private static final int DEFAULT_IMAGES_PER_SEGMENT = 3;
    private static final int MIN_IMAGES_PER_SEGMENT = 1;
    private static final int MAX_IMAGES_PER_SEGMENT = 5;
    private static final int REGENERATE_COST = 5;
    private static final int COST_PER_IMAGE = 3;
    private static final int VIDEO_BG_COST = 20;
    private static final int COST_PER_TEXT_VARIANT = 3;

    private static final Pattern SEQ_ID = Pattern.compile("S(\\d+)", Pattern.CASE_INSENSITIVE);

    private final VideoAnalysisRepository videoAnalysisRepository;
    private final VideoSegmentRepository videoSegmentRepository;
    private final UserRepository userRepository;
    private final CreditService creditService;
    private final ApplicationEventPublisher eventPublisher;
    private final NanaBananaImageService nanaBananaImageService;
    private final DeepSeekTextVariantService deepSeekTextVariantService;
    private final StorageService storageService;

    @Transactional
    public VideoAnalysisResponse startAnalysis(UUID userId, String videoR2Url, Integer imagesPerSegment) {
        if (videoR2Url == null || videoR2Url.isBlank()) {
            throw new BusinessException("VIDEO_URL_REQUIRED", "URL vidéo requise");
        }
        int resolvedImagesPerSegment = resolveImagesPerSegment(imagesPerSegment);
        if (creditService.getBalance(userId) < BASE_ANALYSIS_COST) {
            throw new com.plateforme.credits.exception.InsufficientCreditsException(
                    BASE_ANALYSIS_COST, creditService.getBalance(userId));
        }

        User user = userRepository.findByIdAndDeletedAtIsNull(userId)
                .orElseThrow(() -> new BusinessException("USER_NOT_FOUND", "Utilisateur introuvable"));

        VideoAnalysis analysis = new VideoAnalysis();
        analysis.setUser(user);
        analysis.setVideoUrl(videoR2Url.trim());
        analysis.setImagesPerSegment(resolvedImagesPerSegment);
        analysis.setStatus(AnalysisStatus.PENDING);
        analysis = videoAnalysisRepository.save(analysis);

        creditService.deduct(userId, BASE_ANALYSIS_COST, "Analyse vidéo IA", analysis.getId());

        eventPublisher.publishEvent(new AnalysisStartedEvent(analysis.getId()));

        return toResponse(analysis, List.of());
    }

    @Transactional
    public VideoAnalysisResponse uploadAndStartAnalysis(
            UUID userId,
            MultipartFile file,
            Integer imagesPerSegment
    ) {
        if (file == null || file.isEmpty()) {
            throw new BusinessException("FILE_REQUIRED", "Fichier MP4 requis");
        }
        if (creditService.getBalance(userId) < BASE_ANALYSIS_COST) {
            throw new com.plateforme.credits.exception.InsufficientCreditsException(
                    BASE_ANALYSIS_COST, creditService.getBalance(userId));
        }
        String key = "analyses/" + userId + "/" + UUID.randomUUID() + ".mp4";
        try {
            String r2Url = storageService.uploadFile(file, key);
            return startAnalysis(userId, r2Url, imagesPerSegment);
        } catch (com.plateforme.credits.exception.InsufficientCreditsException e) {
            throw e;
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            log.error("Upload analyse échoué user={} : {}", userId, e.getMessage());
            throw new BusinessException("UPLOAD_FAILED", "Impossible d'uploader la vidéo");
        }
    }

    @Transactional(readOnly = true)
    public PagedResponse<VideoAnalysisResponse> getMyAnalyses(UUID userId, Pageable pageable) {
        Page<VideoAnalysis> page = videoAnalysisRepository.findByUser_IdOrderByCreatedAtDesc(userId, pageable);
        return PagedResponse.fromPage(page.map(a -> toResponse(a, List.of())));
    }

    @Transactional(readOnly = true)
    public VideoAnalysisResponse getAnalysis(UUID userId, UUID analysisId) {
        VideoAnalysis analysis = videoAnalysisRepository.findByIdAndUser_Id(analysisId, userId)
                .orElseThrow(() -> new BusinessException("ANALYSIS_NOT_FOUND", "Analyse introuvable"));
        List<VideoSegment> segments = videoSegmentRepository.findByAnalysis_IdOrderBySeqNumberAsc(analysisId);
        return toResponse(analysis, segments);
    }

    @Transactional
    public VideoAnalysisResponse generateTextVariants(
            UUID userId, UUID analysisId, int variantCount, String theme) {
        if (variantCount < 1) {
            throw new BusinessException("INVALID_VARIANT_COUNT", "Au moins 1 variante requise");
        }

        VideoAnalysis analysis = videoAnalysisRepository.findByIdAndUser_Id(analysisId, userId)
                .orElseThrow(() -> new BusinessException("ANALYSIS_NOT_FOUND", "Analyse introuvable"));

        if (analysis.getStatus() != AnalysisStatus.DONE) {
            throw new BusinessException("ANALYSIS_NOT_READY", "L'analyse doit être terminée");
        }

        List<VideoSegment> segments = videoSegmentRepository.findByAnalysis_IdOrderBySeqNumberAsc(analysisId);
        String globalText = resolveGlobalText(analysis, segments);
        if (globalText.isBlank()) {
            throw new BusinessException("GLOBAL_TEXT_EMPTY", "Aucun texte à l'écran dans cette analyse");
        }

        int cost = variantCount * COST_PER_TEXT_VARIANT;
        if (creditService.getBalance(userId) < cost) {
            throw new com.plateforme.credits.exception.InsufficientCreditsException(
                    cost, creditService.getBalance(userId));
        }

        creditService.deduct(userId, cost,
                "Variantes texte (" + variantCount + ")", analysisId);
        try {
            List<String> newVariants = deepSeekTextVariantService.generateVariants(
                    globalText, theme, variantCount);

            List<String> merged = new ArrayList<>(
                    analysis.getTextVariants() != null ? analysis.getTextVariants() : List.of());
            merged.addAll(newVariants);

            analysis.setGlobalText(globalText);
            analysis.setTextVariants(merged);
            if (theme != null && !theme.isBlank()) {
                analysis.setTextVariantTheme(theme.trim());
            }
            int used = analysis.getCreditsUsed() != null ? analysis.getCreditsUsed() : 0;
            analysis.setCreditsUsed(used + cost);
            videoAnalysisRepository.save(analysis);

            return toResponse(analysis, segments);
        } catch (Exception e) {
            creditService.refund(userId, cost, "Refund variantes texte échouées", analysisId);
            throw e;
        }
    }

    @Transactional
    public SegmentResponse generateSegmentImages(
            UUID userId,
            UUID segmentId,
            GenerateSegmentImagesRequest request
    ) {
        VideoSegment segment = videoSegmentRepository.findByIdAndAnalysis_User_Id(segmentId, userId)
                .orElseThrow(() -> new BusinessException("SEGMENT_NOT_FOUND", "Segment introuvable"));

        String prompt = request.prompt().trim();
        if (prompt.isBlank()) {
            throw new BusinessException("IMAGE_PROMPT_REQUIRED", "Le prompt image est requis");
        }
        if (!ImageGenerationFormats.isSupported(request.aspectRatio())) {
            throw new BusinessException("INVALID_IMAGE_FORMAT", "Format image non supporté");
        }

        int count = request.imageCount();
        int cost = COST_PER_IMAGE * count;
        if (creditService.getBalance(userId) < cost) {
            throw new com.plateforme.credits.exception.InsufficientCreditsException(
                    cost, creditService.getBalance(userId));
        }

        creditService.deduct(userId, cost, "Génération images (" + count + ")", segmentId);
        try {
            long batch = System.currentTimeMillis();
            List<String> newUrls = nanaBananaImageService.generateImages(
                    segmentId,
                    prompt,
                    request.aspectRatio().trim(),
                    count,
                    false,
                    batch
            );
            if (newUrls.isEmpty()) {
                throw new BusinessException("IMAGE_GENERATION_FAILED",
                        "Aucune image n'a pu être générée. Réessayez plus tard.");
            }
            List<String> merged = new ArrayList<>(segment.getGeneratedImages() != null
                    ? segment.getGeneratedImages()
                    : List.of());
            merged.addAll(newUrls);
            segment.setGeneratedImages(merged);
            segment.setImagePrompt(prompt);
            videoSegmentRepository.save(segment);
            return toSegmentResponse(segment);
        } catch (Exception e) {
            creditService.refund(userId, cost, "Refund génération images échouée", segmentId);
            throw e;
        }
    }

    @Transactional
    public SegmentResponse regenerateSegmentImages(UUID userId, UUID segmentId) {
        VideoSegment segment = videoSegmentRepository.findByIdAndAnalysis_User_Id(segmentId, userId)
                .orElseThrow(() -> new BusinessException("SEGMENT_NOT_FOUND", "Segment introuvable"));

        if (segment.getImagePrompt() == null || segment.getImagePrompt().isBlank()) {
            throw new BusinessException("IMAGE_PROMPT_MISSING", "Aucun prompt image pour ce segment");
        }

        if (creditService.getBalance(userId) < REGENERATE_COST) {
            throw new com.plateforme.credits.exception.InsufficientCreditsException(
                    REGENERATE_COST, creditService.getBalance(userId));
        }

        creditService.deduct(userId, REGENERATE_COST, "Régénération images segment", segmentId);
        try {
            int imageCount = resolveImagesPerSegment(segment.getAnalysis().getImagesPerSegment());
            List<String> newUrls = nanaBananaImageService.generateImages(
                    segmentId, segment.getImagePrompt(), imageCount);
            segment.setGeneratedImages(newUrls);
            videoSegmentRepository.save(segment);
            return toSegmentResponse(segment);
        } catch (Exception e) {
            creditService.refund(userId, REGENERATE_COST, "Refund régénération échouée", segmentId);
            throw e;
        }
    }

    @Transactional
    public SegmentResponse generateVideoBackground(UUID userId, UUID segmentId, int durationSeconds, String videoPrompt, String aspectRatio) {
        int supportedDuration = durationSeconds <= 6 ? 6 : 10;

        VideoSegment segment = videoSegmentRepository.findByIdAndAnalysis_User_Id(segmentId, userId)
                .orElseThrow(() -> new BusinessException("SEGMENT_NOT_FOUND", "Segment introuvable"));

        if (segment.isVideoGenerating()) {
            throw new BusinessException("VIDEO_GENERATION_IN_PROGRESS", "Une génération vidéo est déjà en cours");
        }

        String effectivePrompt = (videoPrompt != null && !videoPrompt.isBlank())
                ? videoPrompt
                : segment.getImagePrompt();

        if (effectivePrompt == null || effectivePrompt.isBlank()) {
            throw new BusinessException("IMAGE_PROMPT_MISSING", "Aucun prompt pour ce segment");
        }

        if (creditService.getBalance(userId) < VIDEO_BG_COST) {
            throw new com.plateforme.credits.exception.InsufficientCreditsException(
                    VIDEO_BG_COST, creditService.getBalance(userId));
        }

        creditService.deduct(userId, VIDEO_BG_COST, "Fond vidéo animé", segmentId);
        segment.setVideoGenerating(true);
        segment.setVideoGenerationError(null);
        segment.setVideoDurationSeconds(supportedDuration);
        videoSegmentRepository.save(segment);

        eventPublisher.publishEvent(new VideoGenerationStartedEvent(segmentId, userId, supportedDuration, effectivePrompt, aspectRatio));

        return toSegmentResponse(segment);
    }

    private static int resolveImagesPerSegment(Integer imagesPerSegment) {
        if (imagesPerSegment == null) {
            return DEFAULT_IMAGES_PER_SEGMENT;
        }
        if (imagesPerSegment < MIN_IMAGES_PER_SEGMENT || imagesPerSegment > MAX_IMAGES_PER_SEGMENT) {
            throw new BusinessException("INVALID_IMAGES_PER_SEGMENT",
                    "Nombre d'images par séquence autorisé : " + MIN_IMAGES_PER_SEGMENT
                            + " à " + MAX_IMAGES_PER_SEGMENT);
        }
        return imagesPerSegment;
    }

    public static int parseSeqNumber(String id) {
        if (id == null) {
            return 1;
        }
        Matcher m = SEQ_ID.matcher(id);
        if (m.find()) {
            return Integer.parseInt(m.group(1));
        }
        String digits = id.replaceAll("\\D+", "");
        return digits.isEmpty() ? 1 : Integer.parseInt(digits);
    }

    public static String buildGlobalText(List<VideoSegment> segments) {
        if (segments == null || segments.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (VideoSegment seg : segments) {
            String text = seg.getTextOverlay();
            if (text == null || text.isBlank()) {
                text = seg.getTranscript();
            }
            if (text == null || text.isBlank()) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append("\n\n");
            }
            int seq = seg.getSeqNumber() != null ? seg.getSeqNumber() : 0;
            sb.append("[S").append(seq).append("]\n").append(text.trim());
        }
        return sb.toString();
    }

    private static String resolveGlobalText(VideoAnalysis analysis, List<VideoSegment> segments) {
        if (analysis.getGlobalText() != null && !analysis.getGlobalText().isBlank()) {
            return analysis.getGlobalText();
        }
        return buildGlobalText(segments);
    }

    public static long parseTime(String estimate) {
        if (estimate == null || estimate.isBlank()) {
            return 0L;
        }
        String[] parts = estimate.trim().split(":");
        try {
            if (parts.length == 2) {
                return (Long.parseLong(parts[0]) * 60 + Long.parseLong(parts[1])) * 1000L;
            }
            if (parts.length == 3) {
                return (Long.parseLong(parts[0]) * 3600
                        + Long.parseLong(parts[1]) * 60
                        + Long.parseLong(parts[2])) * 1000L;
            }
        } catch (NumberFormatException ignored) {
            // fall through
        }
        return 0L;
    }

    private VideoAnalysisResponse toResponse(VideoAnalysis analysis, List<VideoSegment> segmentEntities) {
        List<SegmentResponse> segments = segmentEntities.stream()
                .map(this::toSegmentResponse)
                .toList();
        String globalText = resolveGlobalText(analysis, segmentEntities);
        return new VideoAnalysisResponse(
                analysis.getId(),
                analysis.getVideoUrl(),
                analysis.getStatus(),
                analysis.getProcessingStage(),
                analysis.getTranscription(),
                globalText.isBlank() ? null : globalText,
                analysis.getTextVariants() != null ? analysis.getTextVariants() : List.of(),
                analysis.getTextVariantTheme(),
                analysis.getSegmentsCount(),
                analysis.getProcessingMs(),
                analysis.getCreditsUsed(),
                analysis.getErrorMessage(),
                segments,
                analysis.getCreatedAt(),
                analysis.getUpdatedAt()
        );
    }

    private SegmentResponse toSegmentResponse(VideoSegment seg) {
        return new SegmentResponse(
                seg.getId(),
                seg.getSeqNumber() != null ? seg.getSeqNumber() : 0,
                seg.getStartTimeMs(),
                seg.getEndTimeMs(),
                seg.getTranscript(),
                seg.getBackgroundDesc(),
                seg.getImagePrompt(),
                seg.getTextOverlay(),
                seg.getAudioDesc(),
                seg.getAudioSuggestions() != null ? seg.getAudioSuggestions() : List.of(),
                seg.getEffectsDesc(),
                seg.getCapCutEffects(),
                seg.getResources(),
                seg.getIntention(),
                seg.getTransitionToNext(),
                seg.getGeneratedImages(),
                seg.getGeneratedVideoUrl(),
                seg.isVideoGenerating(),
                seg.getVideoGenerationError(),
                seg.getVideoDurationSeconds()
        );
    }
}
