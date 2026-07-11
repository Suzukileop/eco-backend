package com.plateforme.user.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.plateforme.shared.exception.BusinessException;
import com.plateforme.user.entity.CreatorProfile;

import java.util.HashMap;
import java.util.Map;

public final class PortfolioSettingsSupport {

    private static final int MAX_JSON_BYTES = 512_000;

    private PortfolioSettingsSupport() {
    }

    public static Map<String, Object> read(CreatorProfile profile) {
        Map<String, Object> settings = profile.getPortfolioSettings();
        if (settings == null || settings.isEmpty()) {
            return Map.of();
        }
        return Map.copyOf(settings);
    }

    public static Map<String, Object> normalize(Map<String, Object> raw, ObjectMapper objectMapper) {
        if (raw == null) {
            return Map.of();
        }
        try {
            String json = objectMapper.writeValueAsString(raw);
            if (json.length() > MAX_JSON_BYTES) {
                throw new BusinessException(
                        "PORTFOLIO_SETTINGS_TOO_LARGE",
                        "Portfolio settings payload is too large.");
            }
            @SuppressWarnings("unchecked")
            Map<String, Object> parsed = objectMapper.readValue(json, Map.class);
            return new HashMap<>(parsed);
        } catch (JsonProcessingException ex) {
            throw new BusinessException("PORTFOLIO_SETTINGS_INVALID", "Portfolio settings JSON is invalid.");
        }
    }
}
