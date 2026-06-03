package com.plateforme.ai.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import com.plateforme.ai.dto.AudioSuggestion;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "video_segments")
@Getter
@Setter
@NoArgsConstructor
public class VideoSegment {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "analysis_id", nullable = false)
    private VideoAnalysis analysis;

    @Column(name = "seq_number", nullable = false)
    private Integer seqNumber;

    @Column(name = "start_time_ms")
    private Long startTimeMs;

    @Column(name = "end_time_ms")
    private Long endTimeMs;

    @Column(columnDefinition = "TEXT")
    private String transcript;

    @Column(name = "background_desc", columnDefinition = "TEXT")
    private String backgroundDesc;

    @Column(name = "image_prompt", columnDefinition = "TEXT")
    private String imagePrompt;

    @Column(name = "text_overlay", columnDefinition = "TEXT")
    private String textOverlay;

    @Column(name = "audio_desc", columnDefinition = "TEXT")
    private String audioDesc;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "audio_suggestions", columnDefinition = "jsonb", nullable = false)
    private List<AudioSuggestion> audioSuggestions = new ArrayList<>();

    @Column(name = "effects_desc", columnDefinition = "TEXT")
    private String effectsDesc;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "capcut_effects", columnDefinition = "jsonb")
    private List<String> capCutEffects = new ArrayList<>();

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private List<String> resources = new ArrayList<>();

    @Column(columnDefinition = "TEXT")
    private String intention;

    @Column(name = "transition_to_next", columnDefinition = "TEXT")
    private String transitionToNext;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "generated_images", columnDefinition = "jsonb")
    private List<String> generatedImages = new ArrayList<>();

    @Column(name = "generated_video_url", length = 500)
    private String generatedVideoUrl;

    @Column(name = "video_generating", nullable = false)
    private boolean videoGenerating = false;

    @Column(name = "video_generation_error", columnDefinition = "TEXT")
    private String videoGenerationError;

    @Column(name = "video_duration_seconds")
    private Integer videoDurationSeconds;

    @Column(name = "created_at", updatable = false, nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @PrePersist
    protected void onCreate() {
        createdAt = LocalDateTime.now();
        if (capCutEffects == null) {
            capCutEffects = new ArrayList<>();
        }
        if (resources == null) {
            resources = new ArrayList<>();
        }
        if (generatedImages == null) {
            generatedImages = new ArrayList<>();
        }
        if (audioSuggestions == null) {
            audioSuggestions = new ArrayList<>();
        }
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = LocalDateTime.now();
    }
}
