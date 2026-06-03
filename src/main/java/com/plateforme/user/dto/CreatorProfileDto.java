package com.plateforme.user.dto;

import java.util.UUID;

public record CreatorProfileDto(
        UUID id,
        UUID userId,
        String bio,
        String niche,
        String websiteUrl,
        String socialLinks,
        Boolean isVerified,
        long portfolioCount
) {}
