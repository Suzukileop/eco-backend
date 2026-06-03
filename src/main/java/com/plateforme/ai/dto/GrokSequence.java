package com.plateforme.ai.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

@JsonIgnoreProperties(ignoreUnknown = true)
public record GrokSequence(
        String id,
        @JsonProperty("start_estimate") String startEstimate,
        @JsonProperty("end_estimate") String endEstimate,
        String background,
        @JsonProperty("image_prompt") String imagePrompt,
        String text,
        @JsonProperty("text_position") String textPosition,
        @JsonProperty("text_style") String textStyle,
        String audio,
        List<String> effects,
        @JsonProperty("capcut_effects") List<String> capCutEffects,
        @JsonProperty("tools_resources") List<String> toolsResources,
        @JsonProperty("audio_suggestions") List<AudioSuggestion> audioSuggestions,
        String intention,
        @JsonProperty("transition_to_next") String transitionToNext
) {
}
