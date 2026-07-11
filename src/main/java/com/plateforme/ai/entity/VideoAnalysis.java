package com.plateforme.ai.entity;

import com.plateforme.user.entity.User;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "video_analyses")
@SQLRestriction("deleted_at IS NULL")
@Getter
@Setter
@NoArgsConstructor
public class VideoAnalysis {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(name = "video_url", nullable = false, length = 500)
    private String videoUrl;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private AnalysisStatus status = AnalysisStatus.PENDING;

    @Enumerated(EnumType.STRING)
    @Column(name = "processing_stage", length = 32)
    private ProcessingStage processingStage;

    @Column(columnDefinition = "TEXT")
    private String transcription;

    @Column(name = "global_text", columnDefinition = "TEXT")
    private String globalText;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "text_variants", columnDefinition = "jsonb", nullable = false)
    private List<String> textVariants = new ArrayList<>();

    @Column(name = "text_variant_theme", columnDefinition = "TEXT")
    private String textVariantTheme;

    @Column(name = "images_per_segment", nullable = false)
    private Integer imagesPerSegment = 3;

    @Column(name = "segments_count")
    private Integer segmentsCount;

    @Column(name = "processing_ms")
    private Long processingMs;

    @Column(name = "credits_used")
    private Integer creditsUsed = 0;

    @Column(name = "error_message", columnDefinition = "TEXT")
    private String errorMessage;

    @Column(name = "deleted_at")
    private LocalDateTime deletedAt;

    @Column(name = "created_at", updatable = false, nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @PrePersist
    protected void onCreate() {
        createdAt = LocalDateTime.now();
        if (status == null) {
            status = AnalysisStatus.PENDING;
        }
        if (creditsUsed == null) {
            creditsUsed = 0;
        }
        if (textVariants == null) {
            textVariants = new ArrayList<>();
        }
        if (imagesPerSegment == null) {
            imagesPerSegment = 3;
        }
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = LocalDateTime.now();
    }
}
