package com.plateforme.ai.repository;

import com.plateforme.ai.entity.VideoAnalysis;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface VideoAnalysisRepository extends JpaRepository<VideoAnalysis, UUID> {

    Page<VideoAnalysis> findByUser_IdOrderByCreatedAtDesc(UUID userId, Pageable pageable);

    Optional<VideoAnalysis> findByIdAndUser_Id(UUID id, UUID userId);
}
