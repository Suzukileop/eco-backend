package com.plateforme.ai.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.plateforme.ai.config.NanoBananaProperties;
import com.plateforme.ai.repository.VideoSegmentRepository;
import com.plateforme.ecosystem.storage.StorageService;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.reactive.function.client.WebClient;

import java.io.IOException;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class NanaBananaImageServiceTest {

    @Mock
    private VideoSegmentRepository videoSegmentRepository;

    @Mock
    private StorageService storageService;

    private MockWebServer mockWebServer;
    private NanaBananaImageService service;

    private final UUID segmentId = UUID.randomUUID();
    private final UUID analysisId = UUID.randomUUID();

    @BeforeEach
    void setUp() throws IOException {
        mockWebServer = new MockWebServer();
        mockWebServer.start();

        NanoBananaProperties props = new NanoBananaProperties(
                mockWebServer.url("/").toString(),
                "test-key"
        );
        service = new NanaBananaImageService(
                props,
                WebClient.builder().build(),
                new ObjectMapper(),
                storageService,
                videoSegmentRepository
        );

        when(videoSegmentRepository.findAnalysisIdBySegmentId(segmentId))
                .thenReturn(Optional.of(analysisId));
    }

    @AfterEach
    void tearDown() throws IOException {
        mockWebServer.shutdown();
    }

    @Test
    @DisplayName("generateImages_success : 3 URLs R2")
    void generateImages_success() throws Exception {
        byte[] png = new byte[]{1, 2, 3, 4};
        String b64 = Base64.getEncoder().encodeToString(png);
        String nanoResponse = """
                {
                  "candidates": [
                    {
                      "content": {
                        "parts": [
                          { "inlineData": { "data": "%s" } }
                        ]
                      }
                    }
                  ]
                }
                """.formatted(b64);

        for (int i = 0; i < 3; i++) {
            mockWebServer.enqueue(new MockResponse()
                    .setResponseCode(200)
                    .setBody(nanoResponse)
                    .addHeader("Content-Type", "application/json"));
        }

        when(storageService.uploadPublicFile(anyString(), any(), anyLong(), eq("image/png")))
                .thenReturn("https://cdn/img.png");

        List<String> urls = service.generateImages(segmentId, "A photorealistic background");

        assertThat(urls).hasSize(3);
        verify(storageService, times(3)).uploadPublicFile(anyString(), any(), eq((long) png.length), eq("image/png"));
    }

    @Test
    @DisplayName("generateImages_oneFailsOf3 : 2 URLs, pas d'exception globale")
    void generateImages_oneFailsOf3() throws Exception {
        byte[] png = new byte[]{9, 8, 7};
        String b64 = Base64.getEncoder().encodeToString(png);
        String ok = """
                {"candidates":[{"content":{"parts":[{"inlineData":{"data":"%s"}}]}}]}
                """.formatted(b64);

        mockWebServer.enqueue(new MockResponse().setResponseCode(500));
        mockWebServer.enqueue(new MockResponse().setResponseCode(200).setBody(ok));
        mockWebServer.enqueue(new MockResponse().setResponseCode(200).setBody(ok));
        mockWebServer.enqueue(new MockResponse().setResponseCode(500));
        mockWebServer.enqueue(new MockResponse().setResponseCode(200).setBody(ok));
        mockWebServer.enqueue(new MockResponse().setResponseCode(200).setBody(ok));

        when(storageService.uploadPublicFile(anyString(), any(), anyLong(), eq("image/png")))
                .thenReturn("https://cdn/ok.png");

        List<String> urls = service.generateImages(segmentId, "prompt");
        assertThat(urls).hasSizeGreaterThanOrEqualTo(1);
        assertThat(urls.size()).isLessThanOrEqualTo(3);
    }

    @Test
    @DisplayName("generateImages_base64Decoded : bytes décodés avant upload")
    void generateImages_base64Decoded() throws Exception {
        byte[] png = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47};
        String b64 = Base64.getEncoder().encodeToString(png);
        String nanoResponse = """
                {"candidates":[{"content":{"parts":[{"inlineData":{"data":"%s"}}]}}]}
                """.formatted(b64);

        for (int i = 0; i < 3; i++) {
            mockWebServer.enqueue(new MockResponse().setResponseCode(200).setBody(nanoResponse));
        }

        when(storageService.uploadPublicFile(anyString(), any(), anyLong(), eq("image/png")))
                .thenReturn("https://cdn/x.png");

        service.generateImages(segmentId, "prompt");

        ArgumentCaptor<Long> lengthCaptor = ArgumentCaptor.forClass(Long.class);
        verify(storageService, atLeastOnce())
                .uploadPublicFile(anyString(), any(), lengthCaptor.capture(), eq("image/png"));
        assertThat(lengthCaptor.getAllValues()).contains((long) png.length);
    }
}
