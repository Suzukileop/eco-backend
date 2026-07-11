package com.plateforme.user.dto;

import java.util.UUID;

public record ProfileServiceDto(
        UUID id,
        int sortOrder,
        String title,
        String description,
        Integer basePriceCents,
        String deadline
) {}
