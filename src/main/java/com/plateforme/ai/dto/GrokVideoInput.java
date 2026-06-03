package com.plateforme.ai.dto;

import java.util.List;

/**
 * Entrée vidéo pour Grok : URL publique distante ou captures JPEG (base64 data URI).
 */
public record GrokVideoInput(
        String publicVideoUrl,
        List<String> frameDataUris
) {
    public static GrokVideoInput fromPublicUrl(String url) {
        return new GrokVideoInput(url, List.of());
    }

    public static GrokVideoInput fromFrames(List<String> frameDataUris) {
        return new GrokVideoInput(null, frameDataUris);
    }

    public boolean usesFrames() {
        return frameDataUris != null && !frameDataUris.isEmpty();
    }
}
