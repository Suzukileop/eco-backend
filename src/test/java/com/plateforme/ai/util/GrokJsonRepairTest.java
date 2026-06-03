package com.plateforme.ai.util;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.plateforme.ai.dto.GrokAnalysisResult;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class GrokJsonRepairTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    @DisplayName("repairIfTruncated : JSON coupé mid-tools_resources devient parseable")
    void repairIfTruncated_truncatedToolsResources() throws Exception {
        String truncated = """
                {
                  "sequences": [
                    {
                      "id": "S1",
                      "start_estimate": "0:00",
                      "end_estimate": "0:08",
                      "background": "Night city",
                      "image_prompt": "Photorealistic background",
                      "text": "WINNERS DON'T POST PLANS.",
                      "audio": "Dark beat",
                      "audio_suggestions": [
                        {
                          "title": "Dark Piano",
                          "source": "Pixabay",
                          "url": "https://pixabay.com/music/",
                          "description": "Instrumental"
                        }
                      ],
                      "effects": ["grain"],
                      "capcut_effects": ["Vignette"],
                      "tools_resources": ["Pexels: night city", "Pixabay: l
                """;

        String repaired = GrokJsonRepair.repairIfTruncated(truncated);
        GrokAnalysisResult result = objectMapper.readValue(repaired, GrokAnalysisResult.class);

        assertThat(result.sequences()).hasSize(1);
        assertThat(result.sequences().getFirst().id()).isEqualTo("S1");
        assertThat(result.sequences().getFirst().audioSuggestions()).hasSize(1);
        assertThat(result.sequences().getFirst().toolsResources()).isNull();
    }
}
