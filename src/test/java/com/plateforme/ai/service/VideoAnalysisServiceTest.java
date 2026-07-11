package com.plateforme.ai.service;

import com.plateforme.ai.dto.GrokAnalysisResult;
import com.plateforme.ai.dto.GrokSequence;
import com.plateforme.ai.dto.GrokVideoInput;
import com.plateforme.ai.entity.AnalysisStatus;
import com.plateforme.ai.entity.ProcessingStage;
import com.plateforme.ai.entity.VideoAnalysis;
import com.plateforme.ai.entity.VideoSegment;
import com.plateforme.ai.repository.VideoAnalysisRepository;
import com.plateforme.ai.repository.VideoSegmentRepository;
import com.plateforme.credits.service.CreditService;
import com.plateforme.shared.service.NotificationService;
import com.plateforme.user.entity.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class VideoAnalysisServiceTest {

    @Mock
    private VideoAnalysisRepository videoAnalysisRepository;

    @Mock
    private VideoSegmentRepository videoSegmentRepository;

    @Mock
    private VideoAnalysisProgressService progressService;

    @Mock
    private VideoMediaResolver videoMediaResolver;

    @Mock
    private CreditService creditService;

    @Mock
    private GrokVideoAnalysisService grokVideoAnalysisService;

    @Mock
    private NanaBananaImageService nanaBananaImageService;

    @Mock
    private NotificationService notificationService;

    @InjectMocks
    private VideoAnalysisAsyncProcessor processor;

    private UUID analysisId;
    private UUID userId;
    private VideoAnalysis analysis;
    private GrokVideoInput grokInput;

    @BeforeEach
    void setUp() throws Exception {
        analysisId = UUID.randomUUID();
        userId = UUID.randomUUID();

        User user = new User();
        user.setId(userId);

        analysis = new VideoAnalysis();
        analysis.setId(analysisId);
        analysis.setUser(user);
        analysis.setVideoUrl("http://localhost:8080/api/storage/analyses/u/v.mp4");
        analysis.setStatus(AnalysisStatus.PENDING);
        analysis.setImagesPerSegment(3);

        grokInput = GrokVideoInput.fromFrames(List.of("data:image/jpeg;base64,AAAA"));
        when(videoMediaResolver.prepareForGrok(anyString())).thenReturn(grokInput);
    }

    @Test
    @DisplayName("processAnalysisAsync_success")
    void processAnalysisAsync_success() throws Exception {
        GrokSequence seq1 = new GrokSequence("S1", "0:00", "0:03", "bg", "img prompt",
                "text", null, null, "audio", List.of(), List.of(), List.of(), List.of(), "int", "cut");
        GrokSequence seq2 = new GrokSequence("S2", "0:03", "0:06", "bg2", "img2",
                "t2", null, null, "a2", List.of(), List.of(), List.of(), List.of(), "i2", "fade");

        GrokAnalysisResult grokResult = new GrokAnalysisResult(
                List.of(seq1, seq2), 2, "style", "tone");

        when(videoAnalysisRepository.findById(analysisId)).thenReturn(Optional.of(analysis));
        when(grokVideoAnalysisService.analyzeVideo(analysisId, grokInput)).thenReturn(grokResult);
        when(videoSegmentRepository.save(any(VideoSegment.class))).thenAnswer(inv -> {
            VideoSegment seg = inv.getArgument(0);
            if (seg.getId() == null) {
                seg.setId(UUID.randomUUID());
            }
            return seg;
        });
        when(nanaBananaImageService.generateImages(any(), anyString(), eq(3)))
                .thenReturn(List.of("https://r2/img1.png", "https://r2/img2.png", "https://r2/img3.png"));

        processor.processAnalysisAsync(analysisId);

        verify(videoMediaResolver).prepareForGrok(analysis.getVideoUrl());
        verify(grokVideoAnalysisService).analyzeVideo(analysisId, grokInput);
        verify(nanaBananaImageService, times(2)).generateImages(any(), anyString(), eq(3));
        verify(progressService).markDone(eq(analysisId), anyString(), anyString(), eq(2), anyLong(), eq(28));
        verify(progressService, never()).markFailed(any(), any(), anyString());
    }

    @Test
    @DisplayName("processAnalysisAsync_grokFails")
    void processAnalysisAsync_grokFails() throws Exception {
        when(videoAnalysisRepository.findById(analysisId)).thenReturn(Optional.of(analysis));
        when(grokVideoAnalysisService.analyzeVideo(any(), any()))
                .thenThrow(new RuntimeException("Grok down"));

        processor.processAnalysisAsync(analysisId);

        verify(progressService).markFailed(analysisId, userId, "Grok down");
        verify(nanaBananaImageService, never()).generateImages(any(), anyString(), anyInt());
    }
}
