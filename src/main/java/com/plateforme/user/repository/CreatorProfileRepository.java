package com.plateforme.user.repository;

import com.plateforme.user.entity.CreatorProfile;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface CreatorProfileRepository extends JpaRepository<CreatorProfile, UUID> {

    Optional<CreatorProfile> findByUserId(UUID userId);

    @Query("""
            SELECT cp FROM CreatorProfile cp JOIN cp.user u
            WHERE u.id = :userId AND u.deletedAt IS NULL
            """)
    Optional<CreatorProfile> findByUserIdAndUserDeletedAtIsNull(@Param("userId") UUID userId);

    Page<CreatorProfile> findByNicheContainingIgnoreCaseAndUser_DeletedAtIsNull(String niche, Pageable pageable);

    @Query("""
            SELECT cp FROM CreatorProfile cp JOIN cp.user u
            WHERE u.deletedAt IS NULL
            AND (LOWER(COALESCE(cp.bio, '')) LIKE LOWER(CONCAT('%', :q, '%'))
                 OR LOWER(COALESCE(cp.niche, '')) LIKE LOWER(CONCAT('%', :q, '%')))
            """)
    Page<CreatorProfile> searchByBioOrNiche(@Param("q") String q, Pageable pageable);

    @Query("""
            SELECT cp FROM CreatorProfile cp JOIN cp.user u
            WHERE u.deletedAt IS NULL
            AND (:niche IS NULL OR :niche = '' OR LOWER(cp.niche) LIKE LOWER(CONCAT('%', :niche, '%')))
            AND (:verified IS NULL OR cp.isVerified = :verified)
            """)
    Page<CreatorProfile> findForMarketplace(
            @Param("niche") String niche,
            @Param("verified") Boolean verified,
            Pageable pageable);
}
