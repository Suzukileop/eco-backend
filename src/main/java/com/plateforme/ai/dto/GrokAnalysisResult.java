package com.plateforme.ai.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;
import java.util.stream.Collectors;

@JsonIgnoreProperties(ignoreUnknown = true)
public record GrokAnalysisResult(
        List<GrokSequence> sequences,
        @JsonProperty("total_sequences") Integer totalSequences,
        @JsonProperty("video_style") String videoStyle,
        @JsonProperty("overall_tone") String overallTone
) {

    public int resolvedSequenceCount() {
        if (totalSequences != null && totalSequences > 0) {
            return totalSequences;
        }
        return sequences != null ? sequences.size() : 0;
    }

    public String toFormattedText() {
        if (sequences == null || sequences.isEmpty()) {
            return "";
        }
        return sequences.stream()
                .map(seq -> "[" + seq.id() + "] " + nullToEmpty(seq.background())
                        + "\nTexte: " + nullToEmpty(seq.text())
                        + "\nAudio: " + nullToEmpty(seq.audio()))
                .collect(Collectors.joining("\n\n"));
    }

    private static String nullToEmpty(String s) {
        return s != null ? s : "";
    }
}
