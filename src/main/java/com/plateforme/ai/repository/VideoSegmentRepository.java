package com.plateforme.ai.repository;

import com.plateforme.ai.entity.VideoSegment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface VideoSegmentRepository extends JpaRepository<VideoSegment, UUID> {

    List<VideoSegment> findByAnalysis_IdOrderBySeqNumberAsc(UUID analysisId);

    Optional<VideoSegment> findByIdAndAnalysis_User_Id(UUID segmentId, UUID userId);

    @Query("SELECT s.analysis.id FROM VideoSegment s WHERE s.id = :segmentId")
    Optional<UUID> findAnalysisIdBySegmentId(@Param("segmentId") UUID segmentId);
}
