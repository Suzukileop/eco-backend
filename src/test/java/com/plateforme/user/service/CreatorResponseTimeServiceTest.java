package com.plateforme.user.service;

import com.plateforme.messaging.repository.DirectMessageRepository;
import com.plateforme.user.entity.CreatorProfile;
import com.plateforme.user.entity.User;
import com.plateforme.user.repository.CreatorProfileRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CreatorResponseTimeServiceTest {

    @Mock
    private DirectMessageRepository directMessageRepository;
    @Mock
    private CreatorProfileRepository creatorProfileRepository;

    @InjectMocks
    private CreatorResponseTimeService creatorResponseTimeService;

    private UUID creatorId;
    private CreatorProfile profile;

    @BeforeEach
    void setUp() {
        creatorId = UUID.randomUUID();
        User user = new User();
        user.setId(creatorId);
        profile = new CreatorProfile();
        profile.setUser(user);
    }

    @Test
    @DisplayName("recalculateAndCache stores average from repository samples")
    void recalculateAndCache_computesAverage() {
        when(creatorProfileRepository.findByUserId(creatorId)).thenReturn(Optional.of(profile));
        when(directMessageRepository.findRecentResponseTimeSeconds(eq(creatorId), eq(30)))
                .thenReturn(List.of(3600.0, 7200.0));

        creatorResponseTimeService.recalculateAndCache(creatorId);

        ArgumentCaptor<CreatorProfile> captor = ArgumentCaptor.forClass(CreatorProfile.class);
        verify(creatorProfileRepository).save(captor.capture());
        CreatorProfile saved = captor.getValue();
        assertThat(saved.getAvgResponseTimeSeconds()).isEqualTo(5400);
        assertThat(saved.getResponseTimeSampleCount()).isEqualTo(2);
        assertThat(saved.getResponseTimeComputedAt()).isNotNull();
    }

    @Test
    @DisplayName("formatResponseTimeLabel returns null below minimum samples")
    void formatResponseTimeLabel_requiresMinimumSamples() {
        assertThat(CreatorResponseTimeService.formatResponseTimeLabel(120, 0)).isNull();
        assertThat(CreatorResponseTimeService.formatResponseTimeLabel(null, 1)).isNull();
    }

    @Test
    @DisplayName("formatResponseTimeLabel returns French buckets")
    void formatResponseTimeLabel_frenchBuckets() {
        assertThat(CreatorResponseTimeService.formatResponseTimeLabel(900, 1))
                .isEqualTo("Répond en moins d'1 heure");
        assertThat(CreatorResponseTimeService.formatResponseTimeLabel(7200, 5))
                .isEqualTo("Répond généralement en quelques heures");
        assertThat(CreatorResponseTimeService.formatResponseTimeLabel(50_000, 5))
                .isEqualTo("Répond généralement dans la journée");
        assertThat(CreatorResponseTimeService.formatResponseTimeLabel(100_000, 5))
                .isEqualTo("Répond généralement sous 2-3 jours");
        assertThat(CreatorResponseTimeService.formatResponseTimeLabel(200_000, 5))
                .isEqualTo("Répond généralement sous 2-3 jours");
    }
}
