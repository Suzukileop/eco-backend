package com.plateforme.ai.repository;

import com.plateforme.ai.entity.CompositionAsset;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface CompositionAssetRepository extends JpaRepository<CompositionAsset, UUID> {
}
