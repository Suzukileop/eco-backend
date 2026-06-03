package com.plateforme.ai.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.plateforme.ai.config.GrokProperties;
import com.plateforme.ai.dto.GrokAnalysisResult;
import com.plateforme.ai.dto.GrokVideoInput;
import com.plateforme.ai.exception.AnalysisParseException;
import com.plateforme.shared.exception.ServiceUnavailableException;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.reactive.function.client.WebClient;

import java.io.IOException;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GrokVideoAnalysisServiceTest {

    private MockWebServer mockWebServer;
    private GrokVideoAnalysisService service;

    @BeforeEach
    void setUp() throws IOException {
        mockWebServer = new MockWebServer();
        mockWebServer.start();

        GrokProperties props = new GrokProperties(
                mockWebServer.url("/").toString(),
                "test-key",
                "grok-4",
                8000,
                0.3
        );
        WebClient client = WebClient.builder().build();
        service = new GrokVideoAnalysisService(props, client, new ObjectMapper());
    }

    @AfterEach
    void tearDown() throws IOException {
        mockWebServer.shutdown();
    }

    @Test
    @DisplayName("analyzeVideo_success : JSON parsé en GrokAnalysisResult")
    void analyzeVideo_success() {
        String grokJson = """
                {
                  "sequences": [
                    {
                      "id": "S1",
                      "start_estimate": "0:00",
                      "end_estimate": "0:03",
                      "background": "Blue gradient",
                      "image_prompt": "Photorealistic background...",
                      "text": "Hello",
                      "audio": "Music",
                      "effects": ["zoom"],
                      "capcut_effects": ["fade"],
                      "tools_resources": ["Pexels"],
                      "intention": "Hook",
                      "transition_to_next": "cut"
                    }
                  ],
                  "total_sequences": 1,
                  "video_style": "modern",
                  "overall_tone": "energetic"
                }
                """;
        String apiResponse;
        try {
            apiResponse = """
                    {
                      "choices": [
                        { "message": { "content": %s } }
                      ]
                    }
                    """.formatted(new ObjectMapper().writeValueAsString(grokJson));
        } catch (Exception e) {
            throw new RuntimeException(e);
        }

        mockWebServer.enqueue(new MockResponse()
                .setResponseCode(200)
                .setBody(apiResponse)
                .addHeader("Content-Type", "application/json"));

        GrokAnalysisResult result = service.analyzeVideo(
                UUID.randomUUID(), GrokVideoInput.fromPublicUrl("https://r2.dev/video.mp4"));

        assertThat(result.resolvedSequenceCount()).isEqualTo(1);
        assertThat(result.sequences()).hasSize(1);
        assertThat(result.sequences().get(0).id()).isEqualTo("S1");
        assertThat(result.sequences().get(0).imagePrompt()).contains("Photorealistic");
    }

    @Test
    @DisplayName("analyzeVideo_malformedJson : AnalysisParseException")
    void analyzeVideo_malformedJson() {
        String apiResponse = """
                { "choices": [ { "message": { "content": "not json at all" } } ] }
                """;
        mockWebServer.enqueue(new MockResponse()
                .setResponseCode(200)
                .setBody(apiResponse)
                .addHeader("Content-Type", "application/json"));

        assertThatThrownBy(() -> service.analyzeVideo(
                UUID.randomUUID(), GrokVideoInput.fromPublicUrl("https://r2.dev/v.mp4")))
                .isInstanceOf(AnalysisParseException.class);
    }

    @Test
    @DisplayName("analyzeVideo_retryOn429 : retry puis succès")
    void analyzeVideo_retryOn429() {
        String grokJson = """
                {"sequences":[],"total_sequences":0,"video_style":"x","overall_tone":"y"}
                """;
        String okBody;
        try {
            okBody = """
                    { "choices": [ { "message": { "content": %s } } ] }
                    """.formatted(new ObjectMapper().writeValueAsString(grokJson));
        } catch (Exception e) {
            throw new RuntimeException(e);
        }

        mockWebServer.enqueue(new MockResponse().setResponseCode(429));
        mockWebServer.enqueue(new MockResponse()
                .setResponseCode(200)
                .setBody(okBody)
                .addHeader("Content-Type", "application/json"));

        GrokAnalysisResult result = service.analyzeVideo(
                UUID.randomUUID(), GrokVideoInput.fromPublicUrl("https://r2.dev/v.mp4"));
        assertThat(result.resolvedSequenceCount()).isZero();
        assertThat(mockWebServer.getRequestCount()).isEqualTo(2);
    }

    @Test
    @DisplayName("analyzeVideo_allRetriesFail : exception propagée")
    void analyzeVideo_allRetriesFail() {
        mockWebServer.enqueue(new MockResponse().setResponseCode(500));
        mockWebServer.enqueue(new MockResponse().setResponseCode(500));
        mockWebServer.enqueue(new MockResponse().setResponseCode(500));

        assertThatThrownBy(() -> service.analyzeVideo(
                UUID.randomUUID(), GrokVideoInput.fromPublicUrl("https://r2.dev/v.mp4")))
                .isInstanceOf(ServiceUnavailableException.class);
        assertThat(mockWebServer.getRequestCount()).isEqualTo(3);
    }
}
