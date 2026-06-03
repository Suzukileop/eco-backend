package com.plateforme.marketplace.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.List;

public record ContentPostRequest(
        @NotBlank
        @Size(max = 300)
        String title,

        @Size(max = 100)
        String genre,

        @NotBlank
        @Size(max = 500)
        String mediaUrl,

        @Size(max = 500)
        String thumbnailUrl,

        @Size(max = 2000)
        String description,

        @Size(max = 200)
        String priceInfo,

        List<String> toolsUsed,

        @Size(max = 50)
        String externalRef,

        Boolean isPublic
) {
    public ContentPostRequest {
        if (isPublic == null) {
            isPublic = Boolean.TRUE;
        }
    }
}
