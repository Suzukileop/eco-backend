package com.plateforme.ai.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "composition_assets")
@Getter
@Setter
@NoArgsConstructor
public class CompositionAsset {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "composition_id")
    private UUID compositionId;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "r2_url", nullable = false, length = 500)
    private String r2Url;

    @Column(name = "file_type", nullable = false, length = 20)
    private String fileType;

    @Column(name = "file_size")
    private Long fileSize;

    @Column(name = "original_name", length = 300)
    private String originalName;

    @Column(name = "created_at", updatable = false, nullable = false)
    private LocalDateTime createdAt;

    @PrePersist
    protected void onCreate() {
        createdAt = LocalDateTime.now();
    }
}
