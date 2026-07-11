package com.plateforme.user.service;

import com.plateforme.messaging.repository.DirectMessageRepository;
import com.plateforme.user.entity.CreatorProfile;
import com.plateforme.user.repository.CreatorProfileRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class CreatorResponseTimeService {

    private static final int MAX_SAMPLES = 30;

    private final DirectMessageRepository directMessageRepository;
    private final CreatorProfileRepository creatorProfileRepository;

    @Async
    public void recalculateAsync(UUID creatorUserId) {
        try {
            recalculateAndCache(creatorUserId);
        } catch (Exception e) {
            log.warn("Failed to recalculate response time for creator={}: {}", creatorUserId, e.getMessage());
        }
    }

    @Transactional
    public void recalculateAndCache(UUID creatorUserId) {
        CreatorProfile profile = creatorProfileRepository.findByUserId(creatorUserId).orElse(null);
        if (profile == null) {
            return;
        }

        List<Double> samples = directMessageRepository.findRecentResponseTimeSeconds(creatorUserId, MAX_SAMPLES);
        if (samples.isEmpty()) {
            profile.setAvgResponseTimeSeconds(null);
            profile.setResponseTimeSampleCount(0);
            profile.setResponseTimeComputedAt(LocalDateTime.now());
            creatorProfileRepository.save(profile);
            log.debug("No response time samples for creator={}", creatorUserId);
            return;
        }

        long totalSeconds = 0;
        for (Double sample : samples) {
            if (sample != null && sample >= 0) {
                totalSeconds += sample.longValue();
            }
        }
        int count = samples.size();
        int avgSeconds = count > 0 ? (int) Math.round((double) totalSeconds / count) : 0;

        profile.setAvgResponseTimeSeconds(avgSeconds);
        profile.setResponseTimeSampleCount(count);
        profile.setResponseTimeComputedAt(LocalDateTime.now());
        creatorProfileRepository.save(profile);
        log.debug("Response time cached for creator={}: avg={}s samples={}", creatorUserId, avgSeconds, count);
    }

    public static String formatResponseTimeLabel(Integer avgSeconds, Integer sampleCount) {
        if (avgSeconds == null || sampleCount == null || sampleCount < ProfileExtensionsSupport.MIN_SAMPLES_FOR_LABEL) {
            return null;
        }
        if (avgSeconds < 3600) {
            return "Répond en moins d'1 heure";
        }
        if (avgSeconds < 21_600) {
            return "Répond généralement en quelques heures";
        }
        if (avgSeconds < 86_400) {
            return "Répond généralement dans la journée";
        }
        return "Répond généralement sous 2-3 jours";
    }
}
