package com.plateforme.ecosystem.storage;

import com.plateforme.ecosystem.config.R2StorageProperties;
import com.plateforme.shared.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;
import software.amazon.awssdk.services.s3.presigner.model.PresignedGetObjectRequest;

import java.io.IOException;
import java.io.InputStream;
import java.time.Duration;
import java.util.Set;

@Service
@RequiredArgsConstructor
@Slf4j
@ConditionalOnProperty(prefix = "app.r2", name = "enabled", havingValue = "true")
public class R2StorageService implements StorageService {

    private static final long MAX_VIDEO_BYTES = 500L * 1024 * 1024;
    private static final long MAX_IMAGE_BYTES = 10L * 1024 * 1024;

    private static final Set<String> VIDEO_TYPES = Set.of("video/mp4", "video/quicktime", "video/webm");
    private static final Set<String> IMAGE_TYPES = Set.of("image/jpeg", "image/png", "image/webp");
    private static final Set<String> AUDIO_TYPES = Set.of(
            "audio/mpeg", "audio/mp3", "audio/wav", "audio/x-wav", "audio/aac",
            "audio/x-aac", "audio/mp4", "audio/ogg", "audio/vorbis");

    private final S3Client s3Client;
    private final S3Presigner s3Presigner;
    private final R2StorageProperties r2;

    @Override
    public String uploadPublicFile(String objectKey, InputStream inputStream, long contentLength, String contentType)
            throws IOException {
        if (objectKey == null || objectKey.isBlank()) {
            throw new IOException("Clé objet vide");
        }
        if (r2.publicBaseUrl().isEmpty()) {
            throw new IOException(
                    "app.r2.public-base-url est requis (ex. https://pub-….r2.dev depuis Cloudflare R2 → Public Development URL)");
        }

        String ct = contentType != null && !contentType.isBlank() ? contentType : "application/octet-stream";

        PutObjectRequest req = PutObjectRequest.builder()
                .bucket(r2.bucket())
                .key(objectKey)
                .contentType(ct)
                .contentLength(contentLength)
                .build();

        s3Client.putObject(req, RequestBody.fromInputStream(inputStream, contentLength));

        String url = publicUrl(objectKey);
        log.info("R2 PutObject bucket={} key={} publicUrl={}", r2.bucket(), objectKey, url);
        return url;
    }

    @Override
    public String uploadFile(MultipartFile file, String objectKey) throws IOException {
        validateMultipart(file, objectKey);
        String contentType = file.getContentType() != null ? file.getContentType() : "application/octet-stream";
        return uploadPublicFile(objectKey, file.getInputStream(), file.getSize(), contentType);
    }

    @Override
    public void deleteFile(String objectKey) throws IOException {
        if (objectKey == null || objectKey.isBlank()) {
            throw new IOException("Clé objet vide");
        }
        s3Client.deleteObject(DeleteObjectRequest.builder()
                .bucket(r2.bucket())
                .key(objectKey)
                .build());
        log.info("R2 DeleteObject bucket={} key={}", r2.bucket(), objectKey);
    }

    @Override
    public String generateSignedUrl(String objectKey, int expiryMinutes) throws IOException {
        if (objectKey == null || objectKey.isBlank()) {
            throw new IOException("Clé objet vide");
        }
        int minutes = Math.max(1, expiryMinutes);
        GetObjectRequest getReq = GetObjectRequest.builder()
                .bucket(r2.bucket())
                .key(objectKey)
                .build();
        PresignedGetObjectRequest presigned = s3Presigner.presignGetObject(GetObjectPresignRequest.builder()
                .signatureDuration(Duration.ofMinutes(minutes))
                .getObjectRequest(getReq)
                .build());
        return presigned.url().toString();
    }

    private void validateMultipart(MultipartFile file, String objectKey) {
        if (file == null || file.isEmpty()) {
            throw new BusinessException("FILE_REQUIRED", "Fichier requis");
        }
        String ct = file.getContentType() != null ? file.getContentType() : "";
        boolean videoPath = objectKey != null && (objectKey.startsWith("models/")
                || objectKey.startsWith("analyses/")
                || objectKey.endsWith(".mp4") || objectKey.endsWith(".mov") || objectKey.endsWith(".webm"));
        boolean audioPath = AUDIO_TYPES.contains(ct)
                || (objectKey != null && (objectKey.endsWith(".mp3") || objectKey.endsWith(".wav")
                || objectKey.endsWith(".aac") || objectKey.endsWith(".ogg")));
        if (videoPath) {
            if (!VIDEO_TYPES.contains(ct)) {
                throw new BusinessException("INVALID_FILE_TYPE",
                        "Types vidéo acceptés : video/mp4, video/quicktime, video/webm");
            }
            if (file.getSize() > MAX_VIDEO_BYTES) {
                throw new BusinessException("FILE_TOO_LARGE", "Taille maximale vidéo : 500 Mo");
            }
        } else if (audioPath) {
            if (file.getSize() > 50L * 1024 * 1024) {
                throw new BusinessException("FILE_TOO_LARGE", "Taille maximale audio : 50 Mo");
            }
        } else {
            if (!IMAGE_TYPES.contains(ct)) {
                throw new BusinessException("INVALID_FILE_TYPE",
                        "Types image acceptés : image/jpeg, image/png, image/webp");
            }
            if (file.getSize() > MAX_IMAGE_BYTES) {
                throw new BusinessException("FILE_TOO_LARGE", "Taille maximale image : 10 Mo");
            }
        }
    }

    private String publicUrl(String objectKey) {
        return trimTrailingSlash(r2.publicBaseUrl()) + "/" + objectKey.replace("\\", "/");
    }

    private static String trimTrailingSlash(String s) {
        String out = s.trim();
        while (out.endsWith("/")) {
            out = out.substring(0, out.length() - 1);
        }
        return out;
    }
}
