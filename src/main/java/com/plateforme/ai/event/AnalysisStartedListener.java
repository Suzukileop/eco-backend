package com.plateforme.ai.event;

import com.plateforme.ai.service.VideoAnalysisAsyncProcessor;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
@RequiredArgsConstructor
public class AnalysisStartedListener {

    private final VideoAnalysisAsyncProcessor videoAnalysisAsyncProcessor;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onAnalysisStarted(AnalysisStartedEvent event) {
        videoAnalysisAsyncProcessor.processAnalysisAsync(event.analysisId());
    }
}
