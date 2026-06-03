package com.plateforme.ai.repository;

import com.plateforme.ai.entity.Composition;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CompositionRepository extends JpaRepository<Composition, UUID> {

    List<Composition> findByUserIdAndDeletedAtIsNull(UUID userId);

    Optional<Composition> findByIdAndUserIdAndDeletedAtIsNull(UUID id, UUID userId);

    Optional<Composition> findByAnalysisIdAndUserIdAndDeletedAtIsNull(UUID analysisId, UUID userId);
}
