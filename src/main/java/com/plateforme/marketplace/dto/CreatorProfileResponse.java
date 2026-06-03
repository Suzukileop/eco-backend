package com.plateforme.marketplace.dto;

import java.util.List;
import java.util.UUID;

public record CreatorProfileResponse(
        UUID userId,
        String fullName,
        String avatarUrl,
        String phone,
        String bio,
        String niche,
        String websiteUrl,
        List<SocialLink> socialLinks,
        boolean isVerified,
        long portfolioCount,
        Double averageRating,
        List<ContentPostResponse> recentPosts
) {}
