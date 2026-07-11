package com.plateforme.ai.event;

import com.plateforme.ai.service.VideoSegmentVideoAsyncProcessor;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
@RequiredArgsConstructor
public class VideoGenerationStartedListener {

    private final VideoSegmentVideoAsyncProcessor videoSegmentVideoAsyncProcessor;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onVideoGenerationStarted(VideoGenerationStartedEvent event) {
        videoSegmentVideoAsyncProcessor.processVideoGenerationAsync(
                event.segmentId(), event.userId(), event.durationSeconds(), event.videoPrompt(), event.aspectRatio());
    }
}
