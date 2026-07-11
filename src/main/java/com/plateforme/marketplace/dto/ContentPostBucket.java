package com.plateforme.marketplace.dto;

public enum ContentPostBucket {
    ACTIVE,
    ARCHIVED,
    TRASH;

    public static ContentPostBucket fromParam(String value) {
        if (value == null || value.isBlank()) {
            return ACTIVE;
        }
        return switch (value.trim().toLowerCase()) {
            case "archived" -> ARCHIVED;
            case "trash" -> TRASH;
            default -> ACTIVE;
        };
    }
}
