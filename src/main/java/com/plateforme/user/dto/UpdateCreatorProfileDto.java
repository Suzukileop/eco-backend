package com.plateforme.user.dto;

import jakarta.validation.constraints.Size;

public record UpdateCreatorProfileDto(
        @Size(max = 1000)
        String bio,

        @Size(max = 150)
        String niche,

        @Size(max = 500)
        String websiteUrl,

        String socialLinks
) {}
