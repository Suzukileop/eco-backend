package com.plateforme.ai.service;

import com.plateforme.ai.dto.GrokVideoInput;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class VideoMediaResolverTest {

    @Mock
    private VideoFrameExtractor videoFrameExtractor;

    private VideoMediaResolver resolver;

    @BeforeEach
    void setUp() throws Exception {
        resolver = new VideoMediaResolver(videoFrameExtractor);
        Path dir = Files.createTempDirectory("video-resolver-test");
        Path video = dir.resolve("analyses/u/test.mp4");
        Files.createDirectories(video.getParent());
        Files.write(video, new byte[] { 0x00, 0x01, 0x02 });

        ReflectionTestUtils.setField(resolver, "localDir", dir.toString());
        ReflectionTestUtils.setField(resolver, "r2Enabled", false);
    }

    @Test
    @DisplayName("localhost URL → frames via ffmpeg")
    void prepareLocalhostUsesFrames() throws Exception {
        when(videoFrameExtractor.extractFrameDataUris(any()))
                .thenReturn(List.of("data:image/jpeg;base64,abc"));

        String url = "http://localhost:8080/api/storage/analyses/u/test.mp4";
        GrokVideoInput input = resolver.prepareForGrok(url);

        assertThat(input.usesFrames()).isTrue();
        assertThat(input.frameDataUris()).hasSize(1);
    }

    @Test
    @DisplayName("URL publique distante → URL inchangée")
    void preparePublicUrl() throws Exception {
        String url = "https://pub-abc.r2.dev/analyses/u/video.mp4";
        GrokVideoInput input = resolver.prepareForGrok(url);
        assertThat(input.publicVideoUrl()).isEqualTo(url);
        assertThat(input.usesFrames()).isFalse();
    }
}
