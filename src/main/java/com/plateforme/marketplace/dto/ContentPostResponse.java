package com.plateforme.marketplace.dto;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

public record ContentPostResponse(
        UUID id,
        String title,
        String genre,
        String mediaUrl,
        String thumbnailUrl,
        String description,
        String priceInfo,
        List<String> toolsUsed,
        String externalRef,
        boolean isPublic,
        int views,
        int likes,
        long portfolioCount,
        LocalDateTime createdAt,
        MinimalUserDto creator
) {}
