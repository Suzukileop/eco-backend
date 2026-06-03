package com.plateforme.marketplace.repository;

import com.plateforme.marketplace.entity.ContentPost;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.UUID;

@Repository
public interface ContentPostRepository extends JpaRepository<ContentPost, UUID> {

    Page<ContentPost> findByCreator_IdOrderByCreatedAtDesc(UUID creatorId, Pageable pageable);

    Page<ContentPost> findByCreator_IdAndIsPublicTrueOrderByCreatedAtDesc(UUID creatorId, Pageable pageable);

    long countByCreator_Id(UUID creatorId);

    @Query("""
            SELECT cp FROM ContentPost cp
            WHERE cp.isPublic = true
            AND (:genre IS NULL OR cp.genre = :genre)
            AND (:q IS NULL OR :q = ''
                OR LOWER(cp.title) LIKE LOWER(CONCAT('%', :q, '%'))
                OR LOWER(cp.genre) LIKE LOWER(CONCAT('%', :q, '%')))
            """)
    Page<ContentPost> findPublicFiltered(
            @Param("genre") String genre,
            @Param("q") String q,
            Pageable pageable);

    @Query("""
            SELECT COALESCE(SUM(cp.views), 0) FROM ContentPost cp
            WHERE cp.creator.id = :creatorId
            """)
    Long sumViewsByCreatorId(@Param("creatorId") UUID creatorId);

    @Query("""
            SELECT COALESCE(SUM(cp.likes), 0) FROM ContentPost cp
            WHERE cp.creator.id = :creatorId
            """)
    Long sumLikesByCreatorId(@Param("creatorId") UUID creatorId);

    boolean existsByExternalRefAndIsPublicTrue(String externalRef);
}
