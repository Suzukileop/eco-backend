package com.plateforme.ai.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.plateforme.ai.repository.CompositionRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Async export runner — isolated in its own bean so that @Async proxy works correctly.
 * The export currently extracts the first background media URL from the composition JSON
 * and marks it as the "exported" file. A real FFmpeg pipeline can replace this.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class CompositionExportService {

    private final CompositionRepository compositionRepository;
    private final ObjectMapper objectMapper;

    @Async
    public void runExport(UUID compositionId) {
        try {
            // Simulate render time
            Thread.sleep(4_000);

            var compositionOpt = compositionRepository.findById(compositionId);
            if (compositionOpt.isEmpty()) {
                log.warn("Export: composition {} introuvable", compositionId);
                return;
            }

            var composition = compositionOpt.get();
            String exportUrl = extractFirstMediaUrl(composition.getCompositionJson());

            if (exportUrl != null) {
                composition.setExportStatus("done");
                composition.setExportUrl(exportUrl);
                log.info("Export composition {} → done (url={})", compositionId, exportUrl);
            } else {
                composition.setExportStatus("failed");
                log.warn("Export composition {} → no media URL found in tracks", compositionId);
            }

            composition.setUpdatedAt(LocalDateTime.now());
            compositionRepository.save(composition);

        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.warn("Export composition {} interrompu", compositionId);
        } catch (Exception e) {
            log.error("Export composition {} échoué: {}", compositionId, e.getMessage());
            compositionRepository.findById(compositionId).ifPresent(c -> {
                c.setExportStatus("failed");
                c.setUpdatedAt(LocalDateTime.now());
                compositionRepository.save(c);
            });
        }
    }

    @SuppressWarnings("unchecked")
    private String extractFirstMediaUrl(String compositionJson) {
        try {
            Map<String, Object> root = objectMapper.readValue(compositionJson, Map.class);
            Map<String, Object> tracks = (Map<String, Object>) root.get("tracks");
            if (tracks == null) return null;

            for (String trackName : List.of("background", "audio", "voiceover")) {
                List<Map<String, Object>> clips = (List<Map<String, Object>>) tracks.get(trackName);
                if (clips == null) continue;
                for (Map<String, Object> clip : clips) {
                    Object url = clip.get("url");
                    if (url instanceof String s && !s.isBlank()) return s;
                }
            }
        } catch (Exception e) {
            log.warn("Extraction URL média échouée: {}", e.getMessage());
        }
        return null;
    }
}
