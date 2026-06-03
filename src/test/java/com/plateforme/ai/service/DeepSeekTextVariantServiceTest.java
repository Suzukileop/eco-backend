package com.plateforme.ai.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.plateforme.ecosystem.config.DeepSeekProperties;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.reactive.function.client.WebClient;

import java.io.IOException;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class DeepSeekTextVariantServiceTest {

    private MockWebServer mockWebServer;
    private DeepSeekTextVariantService service;

    @BeforeEach
    void setUp() throws IOException {
        mockWebServer = new MockWebServer();
        mockWebServer.start();

        DeepSeekProperties props = new DeepSeekProperties(
                mockWebServer.url("/").toString(),
                "test-key",
                "deepseek-chat",
                500,
                0.7,
                false
        );
        WebClient client = WebClient.builder().build();
        service = new DeepSeekTextVariantService(props, client, new ObjectMapper());
    }

    @AfterEach
    void tearDown() throws IOException {
        mockWebServer.shutdown();
    }

    @Test
    @DisplayName("generateVariants_success")
    void generateVariants_success() throws Exception {
        String variantsJson = """
                {"variants":["Variante A","Variante B"]}
                """;
        String apiResponse = """
                {
                  "choices": [
                    { "message": { "content": %s } }
                  ]
                }
                """.formatted(new ObjectMapper().writeValueAsString(variantsJson));

        mockWebServer.enqueue(new MockResponse()
                .setBody(apiResponse)
                .addHeader("Content-Type", "application/json"));

        List<String> result = service.generateVariants("Texte original", "motivation", 2);

        assertThat(result).containsExactly("Variante A", "Variante B");
    }
}
