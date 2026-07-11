package com.plateforme.ai.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.plateforme.ai.dto.CompositionResponse;
import com.plateforme.ai.dto.CreateCompositionRequest;
import com.plateforme.ai.dto.ExportCompositionRequest;
import com.plateforme.ai.dto.ExportStatusResponse;
import com.plateforme.ai.dto.SaveCompositionRequest;
import com.plateforme.ai.dto.UploadAssetResponse;
import com.plateforme.ai.entity.Composition;
import com.plateforme.ai.entity.CompositionAsset;
import com.plateforme.ai.repository.CompositionAssetRepository;
import com.plateforme.ai.repository.CompositionRepository;
import com.plateforme.ai.repository.VideoAnalysisRepository;
import com.plateforme.ecosystem.storage.StorageService;
import com.plateforme.shared.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class CompositionService {

    private static final long MAX_AUDIO_BYTES = 50L * 1024 * 1024;
    private static final long MAX_IMAGE_BYTES = 10L * 1024 * 1024;
    private static final long MAX_VIDEO_BYTES = 200L * 1024 * 1024;

    private static final Set<String> AUDIO_EXTENSIONS = Set.of("mp3", "wav", "aac", "m4a", "ogg");
    private static final Set<String> IMAGE_EXTENSIONS = Set.of("jpg", "jpeg", "png", "webp");
    private static final Set<String> VIDEO_EXTENSIONS = Set.of("mp4", "mov", "webm");

    private final CompositionRepository compositionRepository;
    private final CompositionAssetRepository compositionAssetRepository;
    private final VideoAnalysisRepository videoAnalysisRepository;
    private final StorageService storageService;
    private final ObjectMapper objectMapper;
    private final CompositionExportService compositionExportService;

    @Transactional
    public CompositionResponse createComposition(UUID userId, CreateCompositionRequest req) {
        UUID analysisId = UUID.fromString(req.analysisId());

        videoAnalysisRepository.findByIdAndUser_Id(analysisId, userId)
                .orElseThrow(() -> new BusinessException("ANALYSIS_NOT_FOUND",
                        "Analyse introuvable ou accès refusé"));

        Composition composition = new Composition();
        composition.setAnalysisId(analysisId);
        composition.setUserId(userId);
        composition.setTitle(req.title() != null ? req.title() : "Ma composition");
        composition.setFormat(req.format() != null ? req.format() : "9:16");
        composition.setCompositionJson("{}");

        composition = compositionRepository.save(composition);
        log.info("Composition {} créée pour user {} sur analyse {}", composition.getId(), userId, analysisId);
        return toResponse(composition);
    }

    @Transactional
    public CompositionResponse saveComposition(UUID compositionId, UUID userId, SaveCompositionRequest req) {
        Composition composition = compositionRepository.findByIdAndUserIdAndDeletedAtIsNull(compositionId, userId)
                .orElseThrow(() -> new BusinessException("COMPOSITION_NOT_FOUND",
                        "Composition introuvable ou accès refusé"));

        composition.setTitle(req.title());
        composition.setFormat(req.format());
        composition.setDurationSeconds(req.durationSeconds());
        composition.setUpdatedAt(LocalDateTime.now());

        try {
            composition.setCompositionJson(objectMapper.writeValueAsString(req.compositionJson()));
        } catch (JsonProcessingException e) {
            log.error("Erreur sérialisation compositionJson pour composition {}: {}", compositionId, e.getMessage());
            throw new BusinessException("INVALID_COMPOSITION_JSON", "Le JSON de composition est invalide");
        }

        composition = compositionRepository.save(composition);
        log.info("Composition {} sauvegardée pour user {}", compositionId, userId);
        return toResponse(composition);
    }

    @Transactional(readOnly = true)
    public CompositionResponse getComposition(UUID compositionId, UUID userId) {
        Composition composition = compositionRepository.findByIdAndUserIdAndDeletedAtIsNull(compositionId, userId)
                .orElseThrow(() -> new BusinessException("COMPOSITION_NOT_FOUND",
                        "Composition introuvable ou accès refusé"));
        return toResponse(composition);
    }

    @Transactional(readOnly = true)
    public List<CompositionResponse> listCompositions(UUID userId) {
        return compositionRepository.findByUserIdAndDeletedAtIsNull(userId)
                .stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional
    public UploadAssetResponse uploadAsset(UUID compositionId, UUID userId, MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BusinessException("FILE_REQUIRED", "Fichier requis");
        }

        compositionRepository.findByIdAndUserIdAndDeletedAtIsNull(compositionId, userId)
                .orElseThrow(() -> new BusinessException("COMPOSITION_NOT_FOUND",
                        "Composition introuvable ou accès refusé"));

        String originalName = file.getOriginalFilename() != null ? file.getOriginalFilename() : "asset";
        String extension = extensionOf(originalName);
        String fileType = resolveFileType(file.getContentType(), extension);
        long maxSize = maxSizeFor(fileType);
        if (file.getSize() > maxSize) {
            throw new BusinessException("FILE_TOO_LARGE",
                    "Fichier trop volumineux (max " + (maxSize / (1024 * 1024)) + " Mo)");
        }

        String key = "compositions/" + compositionId + "/assets/" + UUID.randomUUID() + "." + extension;
        try {
            String contentType = file.getContentType() != null ? file.getContentType() : "application/octet-stream";
            String assetUrl = storageService.uploadPublicFile(key, file.getInputStream(), file.getSize(), contentType);

            CompositionAsset asset = new CompositionAsset();
            asset.setCompositionId(compositionId);
            asset.setUserId(userId);
            asset.setR2Url(assetUrl);
            asset.setFileType(fileType);
            asset.setFileSize(file.getSize());
            asset.setOriginalName(originalName);
            compositionAssetRepository.save(asset);

            log.info("Asset {} uploadé pour composition {} (type={})", asset.getId(), compositionId, fileType);
            return new UploadAssetResponse(assetUrl, fileType);
        } catch (IOException e) {
            log.error("Upload asset composition {} échoué : {}", compositionId, e.getMessage());
            throw new BusinessException("UPLOAD_FAILED", "Impossible d'uploader le fichier");
        }
    }

    private static String extensionOf(String filename) {
        int dot = filename.lastIndexOf('.');
        if (dot < 0 || dot == filename.length() - 1) {
            return "bin";
        }
        return filename.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    private static String resolveFileType(String contentType, String extension) {
        if (contentType != null) {
            if (contentType.startsWith("audio/")) {
                return "audio";
            }
            if (contentType.startsWith("image/")) {
                return "image";
            }
            if (contentType.startsWith("video/")) {
                return "video";
            }
        }
        if (AUDIO_EXTENSIONS.contains(extension)) {
            return "audio";
        }
        if (IMAGE_EXTENSIONS.contains(extension)) {
            return "image";
        }
        if (VIDEO_EXTENSIONS.contains(extension)) {
            return "video";
        }
        throw new BusinessException("UNSUPPORTED_FILE_TYPE",
                "Type de fichier non supporté (audio, image ou vidéo uniquement)");
    }

    private static long maxSizeFor(String fileType) {
        return switch (fileType) {
            case "audio" -> MAX_AUDIO_BYTES;
            case "image" -> MAX_IMAGE_BYTES;
            case "video" -> MAX_VIDEO_BYTES;
            default -> MAX_IMAGE_BYTES;
        };
    }

    // ── Export ────────────────────────────────────────────────────────────────

    @Transactional
    public ExportStatusResponse startExport(UUID compositionId, UUID userId, ExportCompositionRequest request) {
        Composition composition = compositionRepository.findByIdAndUserIdAndDeletedAtIsNull(compositionId, userId)
                .orElseThrow(() -> new BusinessException("COMPOSITION_NOT_FOUND",
                        "Composition introuvable ou accès refusé"));

        if ("exporting".equals(composition.getExportStatus())) {
            return new ExportStatusResponse("exporting",
                    null,
                    compositionExportService.getProgress(compositionId),
                    composition.getExportJobId() != null ? composition.getExportJobId() : "pending");
        }

        ExportCompositionRequest opts = request != null ? request : new ExportCompositionRequest(
                null, null, null, null, null);

        String jobId = UUID.randomUUID().toString();
        composition.setExportStatus("exporting");
        composition.setExportJobId(jobId);
        composition.setExportUrl(null);
        composition.setUpdatedAt(LocalDateTime.now());
        compositionRepository.save(composition);

        log.info("Export démarré pour composition {} (job={}, resolution={}, fps={})",
                compositionId, jobId, opts.resolvedResolution(), opts.resolvedFps());

        compositionExportService.runExport(compositionId, opts);

        return new ExportStatusResponse("exporting", null, 0, jobId);
    }

    @Transactional(readOnly = true)
    public ExportStatusResponse getExportStatus(UUID compositionId, UUID userId) {
        Composition composition = compositionRepository.findByIdAndUserIdAndDeletedAtIsNull(compositionId, userId)
                .orElseThrow(() -> new BusinessException("COMPOSITION_NOT_FOUND",
                        "Composition introuvable ou accès refusé"));

        String status = composition.getExportStatus() != null ? composition.getExportStatus() : "idle";
        int progress = switch (status) {
            case "exporting" -> compositionExportService.getProgress(compositionId);
            case "done" -> 100;
            default -> 0;
        };

        return new ExportStatusResponse(
                status,
                composition.getExportUrl(),
                progress,
                composition.getExportJobId()
        );
    }

    private CompositionResponse toResponse(Composition c) {
        Object parsedJson;
        try {
            parsedJson = objectMapper.readValue(c.getCompositionJson(), Object.class);
        } catch (JsonProcessingException e) {
            log.warn("Impossible de désérialiser compositionJson pour composition {}, retour brut", c.getId());
            parsedJson = c.getCompositionJson();
        }

        return new CompositionResponse(
                c.getId().toString(),
                c.getAnalysisId().toString(),
                c.getUserId().toString(),
                c.getTitle(),
                parsedJson,
                c.getFormat(),
                c.getDurationSeconds(),
                c.getExportStatus(),
                c.getExportUrl(),
                c.getCreatedAt() != null ? c.getCreatedAt().toString() : null,
                c.getUpdatedAt() != null ? c.getUpdatedAt().toString() : null
        );
    }
}
