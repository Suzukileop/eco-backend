package com.plateforme.ai.service;

import com.plateforme.shared.exception.BusinessException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/**
 * Extrait des images JPEG depuis une vidéo locale (ffmpeg requis).
 */
@Service
@Slf4j
public class VideoFrameExtractor {

    private static final int MAX_FRAMES = 16;
    private static final double FRAMES_PER_SECOND = 0.33;

    public List<String> extractFrameDataUris(Path videoFile) throws IOException {
        if (!Files.exists(videoFile) || !Files.isRegularFile(videoFile)) {
            throw new BusinessException("VIDEO_FILE_NOT_FOUND", "Fichier vidéo introuvable");
        }
        if (!isFfmpegAvailable()) {
            throw new BusinessException(
                    "FFMPEG_NOT_AVAILABLE",
                    "ffmpeg est requis pour analyser une vidéo en local. Installez ffmpeg ou activez R2 avec une URL publique.");
        }

        Path tempDir = Files.createTempDirectory("grok-frames-");
        try {
            Path pattern = tempDir.resolve("frame_%03d.jpg");
            Process process = new ProcessBuilder(
                    "ffmpeg", "-y",
                    "-i", videoFile.toAbsolutePath().toString(),
                    "-vf", "fps=" + FRAMES_PER_SECOND,
                    "-frames:v", String.valueOf(MAX_FRAMES),
                    "-q:v", "4",
                    pattern.toAbsolutePath().toString()
            ).redirectErrorStream(true).start();

            String output = readProcessOutput(process);
            boolean finished = process.waitFor(90, TimeUnit.SECONDS);
            if (!finished) {
                process.destroyForcibly();
                throw new BusinessException("FFMPEG_TIMEOUT", "Extraction des images vidéo expirée");
            }
            if (process.exitValue() != 0) {
                log.warn("ffmpeg exit={} output={}", process.exitValue(), truncate(output, 500));
                throw new BusinessException("FFMPEG_FAILED", "Impossible d'extraire les images de la vidéo");
            }

            List<String> dataUris = new ArrayList<>();
            try (Stream<Path> paths = Files.list(tempDir)) {
                paths.filter(p -> p.getFileName().toString().endsWith(".jpg"))
                        .sorted(Comparator.comparing(p -> p.getFileName().toString()))
                        .forEach(p -> {
                            try {
                                byte[] bytes = Files.readAllBytes(p);
                                String b64 = Base64.getEncoder().encodeToString(bytes);
                                dataUris.add("data:image/jpeg;base64," + b64);
                            } catch (IOException e) {
                                log.warn("Lecture frame ignorée {} : {}", p, e.getMessage());
                            }
                        });
            }

            if (dataUris.isEmpty()) {
                throw new BusinessException("FFMPEG_NO_FRAMES", "Aucune image extraite de la vidéo");
            }

            log.info("Extraction ffmpeg : {} frame(s) depuis {}", dataUris.size(), videoFile.getFileName());
            return dataUris;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new BusinessException("FFMPEG_INTERRUPTED", "Extraction vidéo interrompue");
        } finally {
            deleteRecursively(tempDir);
        }
    }

    private boolean isFfmpegAvailable() {
        try {
            Process p = new ProcessBuilder("ffmpeg", "-version").redirectErrorStream(true).start();
            return p.waitFor(5, TimeUnit.SECONDS) && p.exitValue() == 0;
        } catch (Exception e) {
            return false;
        }
    }

    private static String readProcessOutput(Process process) throws IOException {
        StringBuilder sb = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
            String line;
            while ((line = reader.readLine()) != null) {
                sb.append(line).append('\n');
            }
        }
        return sb.toString();
    }

    private static void deleteRecursively(Path dir) {
        try (Stream<Path> walk = Files.walk(dir)) {
            walk.sorted(Comparator.reverseOrder()).forEach(p -> {
                try {
                    Files.deleteIfExists(p);
                } catch (IOException ignored) {
                    // ignore
                }
            });
        } catch (IOException ignored) {
            // ignore
        }
    }

    private static String truncate(String s, int max) {
        if (s == null || s.length() <= max) {
            return s;
        }
        return s.substring(0, max) + "…";
    }
}
