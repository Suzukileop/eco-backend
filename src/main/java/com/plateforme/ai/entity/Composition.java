package com.plateforme.ai.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "compositions")
@SQLRestriction("deleted_at IS NULL")
@Getter
@Setter
@NoArgsConstructor
public class Composition {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "analysis_id", nullable = false)
    private UUID analysisId;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "title", nullable = false, length = 300)
    private String title;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "composition_json", nullable = false, columnDefinition = "jsonb")
    private String compositionJson;

    @Column(name = "format", nullable = false, length = 10)
    private String format;

    @Column(name = "duration_seconds", nullable = false)
    private Double durationSeconds;

    @Column(name = "export_status", length = 20)
    private String exportStatus;

    @Column(name = "export_url", length = 500)
    private String exportUrl;

    @Column(name = "export_job_id", length = 100)
    private String exportJobId;

    @Column(name = "credits_used")
    private Integer creditsUsed;

    @Column(name = "created_at", updatable = false, nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @Column(name = "deleted_at")
    private LocalDateTime deletedAt;

    @PrePersist
    protected void onCreate() {
        createdAt = LocalDateTime.now();
        updatedAt = LocalDateTime.now();
        if (compositionJson == null) {
            compositionJson = "{}";
        }
        if (exportStatus == null) {
            exportStatus = "idle";
        }
        if (creditsUsed == null) {
            creditsUsed = 0;
        }
        if (durationSeconds == null) {
            durationSeconds = 0.0;
        }
        if (format == null) {
            format = "9:16";
        }
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = LocalDateTime.now();
    }
}
