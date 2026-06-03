package com.plateforme.ai.service;

import com.plateforme.ai.dto.GrokVideoInput;
import com.plateforme.shared.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

/**
 * Prépare l'entrée vidéo pour Grok (URL publique ou frames extraites en local).
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class VideoMediaResolver {

    private static final long MAX_INLINE_BYTES = 25L * 1024 * 1024;
    private static final String STORAGE_PREFIX = "/api/storage/";

    private final VideoFrameExtractor videoFrameExtractor;

    @Value("${app.storage.local-dir:./build/storage-uploads}")
    private String localDir;

    @Value("${app.r2.enabled:false}")
    private boolean r2Enabled;

    public GrokVideoInput prepareForGrok(String videoUrl) throws IOException {
        if (videoUrl == null || videoUrl.isBlank()) {
            throw new BusinessException("VIDEO_URL_REQUIRED", "URL vidéo requise");
        }

        if (!requiresFrameExtraction(videoUrl)) {
            log.info("Grok : URL publique distante");
            return GrokVideoInput.fromPublicUrl(videoUrl.trim());
        }

        if (r2Enabled) {
            throw new BusinessException(
                    "GROK_LOCAL_URL",
                    "URL locale détectée alors que R2 est activé — vérifiez l'URL stockée.");
        }

        String objectKey = extractObjectKey(videoUrl);
        Path file = resolveLocalFile(objectKey);
        if (!Files.exists(file) || !Files.isRegularFile(file)) {
            throw new BusinessException("VIDEO_FILE_NOT_FOUND",
                    "Fichier vidéo introuvable sur le serveur : " + objectKey);
        }

        long size = Files.size(file);
        if (size > MAX_INLINE_BYTES) {
            throw new BusinessException(
                    "VIDEO_TOO_LARGE_FOR_INLINE",
                    "Vidéo trop volumineuse pour l'analyse en local (max 25 Mo). "
                            + "Activez Cloudflare R2 (R2_ENABLED=true) pour les grosses vidéos.");
        }

        log.info("Grok : extraction frames ffmpeg clé={} ({} octets)", objectKey, size);
        return GrokVideoInput.fromFrames(videoFrameExtractor.extractFrameDataUris(file));
    }

    boolean requiresFrameExtraction(String videoUrl) {
        String lower = videoUrl.toLowerCase(Locale.ROOT);
        if (lower.contains("localhost") || lower.contains("127.0.0.1")) {
            return true;
        }
        return lower.contains(STORAGE_PREFIX) && !r2Enabled;
    }

    String extractObjectKey(String videoUrl) {
        try {
            URI uri = URI.create(videoUrl.trim());
            String path = uri.getPath();
            if (path != null && path.contains(STORAGE_PREFIX)) {
                int idx = path.indexOf(STORAGE_PREFIX);
                return path.substring(idx + STORAGE_PREFIX.length());
            }
        } catch (Exception ignored) {
            // fall through
        }
        int idx = videoUrl.indexOf(STORAGE_PREFIX);
        if (idx >= 0) {
            return videoUrl.substring(idx + STORAGE_PREFIX.length());
        }
        throw new BusinessException("VIDEO_URL_INVALID", "Impossible d'extraire la clé stockage de l'URL");
    }

    private Path resolveLocalFile(String objectKey) throws IOException {
        Path storageRoot = Path.of(localDir).toAbsolutePath().normalize();
        Path target = storageRoot.resolve(objectKey).normalize();
        if (!target.startsWith(storageRoot)) {
            throw new IOException("Chemin de fichier invalide");
        }
        return target;
    }
}
