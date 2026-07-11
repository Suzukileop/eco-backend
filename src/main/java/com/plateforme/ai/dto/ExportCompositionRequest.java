package com.plateforme.ai.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Paramètres d'export vidéo (panneau CapCut).
 */
public record ExportCompositionRequest(
        @Size(max = 80)
        String fileName,

        @Pattern(regexp = "480p|720p|1080p", message = "resolution must be 480p, 720p or 1080p")
        String resolution,

        @Pattern(regexp = "recommended|high|low", message = "quality must be recommended, high or low")
        String quality,

        @Min(24) @Max(60)
        Integer fps,

        @Pattern(regexp = "mp4", message = "format must be mp4")
        String format
) {
    public String resolvedFileName() {
        if (fileName == null || fileName.isBlank()) {
            return "export";
        }
        return fileName.trim().replaceAll("[^\\w\\- .]", "").substring(0, Math.min(80, fileName.trim().length()));
    }

    public String resolvedResolution() {
        return resolution != null && !resolution.isBlank() ? resolution : "720p";
    }

    public String resolvedQuality() {
        return quality != null && !quality.isBlank() ? quality : "recommended";
    }

    public int resolvedFps() {
        if (fps == null) return 30;
        if (fps <= 24) return 24;
        if (fps >= 60) return 60;
        return 30;
    }

    public String resolvedFormat() {
        return "mp4";
    }
}
