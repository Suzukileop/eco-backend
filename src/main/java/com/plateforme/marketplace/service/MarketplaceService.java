package com.plateforme.marketplace.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.plateforme.marketplace.dto.ContentPostResponse;
import com.plateforme.marketplace.dto.CreatorProfileResponse;
import com.plateforme.marketplace.dto.SocialLink;
import com.plateforme.marketplace.entity.ContentPost;
import com.plateforme.marketplace.repository.ContentPostRepository;
import com.plateforme.shared.exception.BusinessException;
import com.plateforme.user.entity.CreatorProfile;
import com.plateforme.user.entity.User;
import com.plateforme.user.repository.CreatorProfileRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class MarketplaceService {

    private final CreatorProfileRepository creatorProfileRepository;
    private final ContentPostRepository contentPostRepository;
    private final ContentPostService contentPostService;
    private final ObjectMapper objectMapper;

    @Transactional(readOnly = true)
    public Page<CreatorProfileResponse> getCreators(String niche, Boolean verified, boolean authenticated,
                                                    Pageable pageable) {
        String nicheFilter = niche != null && !niche.isBlank() ? niche.trim() : null;

        return creatorProfileRepository.findForMarketplace(nicheFilter, verified, pageable)
                .map(profile -> toCreatorCard(profile, authenticated));
    }

    @Transactional(readOnly = true)
    public Page<CreatorProfileResponse> searchCreators(String keyword, boolean authenticated, Pageable pageable) {
        if (keyword == null || keyword.isBlank()) {
            return creatorProfileRepository.findForMarketplace(null, null, pageable)
                    .map(profile -> toCreatorCard(profile, authenticated));
        }
        return creatorProfileRepository.searchByBioOrNiche(keyword.trim(), pageable)
                .map(profile -> toCreatorCard(profile, authenticated));
    }

    @Transactional(readOnly = true)
    public CreatorProfileResponse getCreatorPublicProfile(UUID userId, boolean authenticated) {
        CreatorProfile profile = creatorProfileRepository.findByUserIdAndUserDeletedAtIsNull(userId)
                .orElseThrow(() -> new BusinessException("CREATOR_NOT_FOUND",
                        "Créateur introuvable : " + userId));

        User user = profile.getUser();
        long portfolioCount = contentPostRepository.countByCreator_Id(userId);

        List<ContentPostResponse> recent = contentPostRepository
                .findByCreator_IdAndIsPublicTrueOrderByCreatedAtDesc(userId, PageRequest.of(0, 6))
                .getContent()
                .stream()
                .map(p -> contentPostService.toResponse(p, portfolioCount))
                .toList();

        List<SocialLink> links = authenticated ? parseSocialLinks(profile.getSocialLinks()) : List.of();
        String phone = authenticated && user.getPhone() != null ? user.getPhone() : null;

        return new CreatorProfileResponse(
                user.getId(),
                user.getFullName(),
                user.getAvatarUrl(),
                phone,
                profile.getBio(),
                profile.getNiche(),
                profile.getWebsiteUrl(),
                links,
                Boolean.TRUE.equals(profile.getIsVerified()),
                portfolioCount,
                null,
                recent
        );
    }

    private CreatorProfileResponse toCreatorCard(CreatorProfile profile, boolean authenticated) {
        User user = profile.getUser();
        long portfolioCount = contentPostRepository.countByCreator_Id(user.getId());

        List<SocialLink> links = authenticated ? parseSocialLinks(profile.getSocialLinks()) : List.of();
        String phone = authenticated && user.getPhone() != null ? user.getPhone() : null;

        return new CreatorProfileResponse(
                user.getId(),
                user.getFullName(),
                user.getAvatarUrl(),
                phone,
                profile.getBio(),
                profile.getNiche(),
                profile.getWebsiteUrl(),
                links,
                Boolean.TRUE.equals(profile.getIsVerified()),
                portfolioCount,
                null,
                Collections.emptyList()
        );
    }

    private List<SocialLink> parseSocialLinks(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            JsonNode root = objectMapper.readTree(json);
            if (!root.isArray()) {
                return List.of();
            }
            List<SocialLink> out = new ArrayList<>();
            for (JsonNode n : root) {
                String platform = "";
                if (n.hasNonNull("platform")) {
                    platform = n.get("platform").asText("");
                } else if (n.hasNonNull("name")) {
                    platform = n.get("name").asText("");
                }
                String url = n.path("url").asText("");
                if (!url.isBlank()) {
                    out.add(new SocialLink(platform, url));
                }
            }
            return out;
        } catch (Exception e) {
            log.warn("Impossible de parser social_links JSON : {}", e.getMessage());
            return List.of();
        }
    }
}
