package com.plateforme.ai.service;

import java.util.Set;

/** Ratios supportés par Nano Banana (imageConfig.aspectRatio). */
public final class ImageGenerationFormats {

    public static final Set<String> SUPPORTED_ASPECT_RATIOS = Set.of(
            "9:16",
            "16:9",
            "1:1",
            "4:5",
            "3:4"
    );

    private ImageGenerationFormats() {
    }

    public static boolean isSupported(String aspectRatio) {
        return aspectRatio != null && SUPPORTED_ASPECT_RATIOS.contains(aspectRatio.trim());
    }
}
