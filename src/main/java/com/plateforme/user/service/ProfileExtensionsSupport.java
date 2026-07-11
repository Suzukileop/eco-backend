package com.plateforme.user.service;

import com.plateforme.shared.exception.BusinessException;
import com.plateforme.user.dto.FaqItemDto;
import com.plateforme.user.dto.ProfileLinkDto;
import com.plateforme.user.dto.ProfileServiceDto;

import java.net.URI;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

public final class ProfileExtensionsSupport {

    static final int MAX_FAQ = 5;
    static final int MAX_SERVICES = 8;
    static final int MAX_LINKS = 10;
    static final int MAX_SPOKEN_LANGUAGES = 10;
    static final int MAX_FAQ_QUESTION = 200;
    static final int MAX_FAQ_ANSWER = 1000;
    static final int MAX_SERVICE_TITLE = 100;
    static final int MAX_SERVICE_DESC = 500;
    static final int MAX_SERVICE_DEADLINE = 100;
    static final int MAX_LANGUAGE_LENGTH = 50;
    static final int MAX_LINK_LABEL = 100;
    static final int MAX_LINK_URL = 500;
    static final int MIN_SAMPLES_FOR_LABEL = 1;

    private static final Set<String> ALLOWED_LINK_TYPES = Set.of("WEBSITE", "SOCIAL", "CTA", "CUSTOM");

    private static final List<String> SPOKEN_LANGUAGE_PRESETS = List.of(
            "Français", "English", "Español", "Deutsch", "Italiano", "Português",
            "العربية", "中文", "日本語", "한국어", "Русский", "Nederlands"
    );

    private ProfileExtensionsSupport() {}

    static String languageMatchKey(String value) {
        if (value == null) {
            return "";
        }
        return Normalizer.normalize(value.trim().toLowerCase(Locale.ROOT), Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "");
    }

    static String canonicalSpokenLanguage(String trimmed) {
        String key = languageMatchKey(trimmed);
        for (String preset : SPOKEN_LANGUAGE_PRESETS) {
            if (languageMatchKey(preset).equals(key)) {
                return preset;
            }
        }
        return trimmed;
    }

    public static String normalizeGender(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        String key = Normalizer.normalize(trimmed.toLowerCase(Locale.ROOT), Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "");
        if (key.equals("homme") || key.equals("man") || key.equals("male") || key.equals("m")) {
            return "Homme";
        }
        if (key.equals("femme") || key.equals("woman") || key.equals("female") || key.equals("f")) {
            return "Femme";
        }
        return null;
    }

    public static List<String> normalizeSpokenLanguages(List<String> raw) {
        if (raw == null || raw.isEmpty()) {
            return List.of();
        }
        Set<String> uniqueKeys = new LinkedHashSet<>();
        List<String> result = new ArrayList<>();
        for (String item : raw) {
            if (item == null) {
                continue;
            }
            String trimmed = item.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            if (trimmed.length() > MAX_LANGUAGE_LENGTH) {
                throw new BusinessException("LANGUAGE_TOO_LONG",
                        "Each language must be at most " + MAX_LANGUAGE_LENGTH + " characters.");
            }
            String canonical = canonicalSpokenLanguage(trimmed);
            String key = languageMatchKey(canonical);
            if (!uniqueKeys.add(key)) {
                continue;
            }
            result.add(canonical);
            if (result.size() > MAX_SPOKEN_LANGUAGES) {
                throw new BusinessException("TOO_MANY_LANGUAGES",
                        "A maximum of " + MAX_SPOKEN_LANGUAGES + " languages is allowed.");
            }
        }
        return List.copyOf(result);
    }

    public static List<FaqItemDto> normalizeFaqItems(List<FaqItemDto> raw) {
        if (raw == null || raw.isEmpty()) {
            return List.of();
        }
        if (raw.size() > MAX_FAQ) {
            throw new BusinessException("TOO_MANY_FAQ",
                    "A maximum of " + MAX_FAQ + " FAQ items is allowed.");
        }
        List<FaqItemDto> normalized = new ArrayList<>();
        for (int i = 0; i < raw.size(); i++) {
            FaqItemDto item = raw.get(i);
            if (item == null) {
                continue;
            }
            String question = requireText(item.question(), "FAQ_QUESTION_REQUIRED", "Each FAQ item needs a question.");
            String answer = requireText(item.answer(), "FAQ_ANSWER_REQUIRED", "Each FAQ item needs an answer.");
            if (question.length() > MAX_FAQ_QUESTION) {
                throw new BusinessException("FAQ_QUESTION_TOO_LONG",
                        "FAQ questions must be at most " + MAX_FAQ_QUESTION + " characters.");
            }
            if (answer.length() > MAX_FAQ_ANSWER) {
                throw new BusinessException("FAQ_ANSWER_TOO_LONG",
                        "FAQ answers must be at most " + MAX_FAQ_ANSWER + " characters.");
            }
            UUID id = item.id() != null ? item.id() : UUID.randomUUID();
            int sortOrder = item.sortOrder() >= 0 ? item.sortOrder() : i;
            normalized.add(new FaqItemDto(id, sortOrder, question, answer));
        }
        normalized.sort((a, b) -> Integer.compare(a.sortOrder(), b.sortOrder()));
        return List.copyOf(normalized);
    }

    public static List<ProfileServiceDto> normalizeServices(List<ProfileServiceDto> raw) {
        if (raw == null || raw.isEmpty()) {
            return List.of();
        }
        if (raw.size() > MAX_SERVICES) {
            throw new BusinessException("TOO_MANY_SERVICES",
                    "A maximum of " + MAX_SERVICES + " services is allowed.");
        }
        List<ProfileServiceDto> normalized = new ArrayList<>();
        for (int i = 0; i < raw.size(); i++) {
            ProfileServiceDto item = raw.get(i);
            if (item == null) {
                continue;
            }
            String title = requireText(item.title(), "SERVICE_TITLE_REQUIRED", "Each service needs a title.");
            if (title.length() > MAX_SERVICE_TITLE) {
                throw new BusinessException("SERVICE_TITLE_TOO_LONG",
                        "Service titles must be at most " + MAX_SERVICE_TITLE + " characters.");
            }
            String description = blankToNull(item.description());
            if (description != null && description.length() > MAX_SERVICE_DESC) {
                throw new BusinessException("SERVICE_DESC_TOO_LONG",
                        "Service descriptions must be at most " + MAX_SERVICE_DESC + " characters.");
            }
            String deadline = blankToNull(item.deadline());
            if (deadline != null && deadline.length() > MAX_SERVICE_DEADLINE) {
                throw new BusinessException("SERVICE_DEADLINE_TOO_LONG",
                        "Service deadlines must be at most " + MAX_SERVICE_DEADLINE + " characters.");
            }
            Integer basePriceCents = item.basePriceCents();
            if (basePriceCents != null && basePriceCents < 0) {
                throw new BusinessException("SERVICE_PRICE_INVALID", "Service base price cannot be negative.");
            }
            UUID id = item.id() != null ? item.id() : UUID.randomUUID();
            int sortOrder = item.sortOrder() >= 0 ? item.sortOrder() : i;
            normalized.add(new ProfileServiceDto(id, sortOrder, title, description, basePriceCents, deadline));
        }
        normalized.sort((a, b) -> Integer.compare(a.sortOrder(), b.sortOrder()));
        return List.copyOf(normalized);
    }

    public static List<ProfileLinkDto> normalizeLinks(List<ProfileLinkDto> raw) {
        if (raw == null || raw.isEmpty()) {
            return List.of();
        }
        if (raw.size() > MAX_LINKS) {
            throw new BusinessException("TOO_MANY_LINKS",
                    "A maximum of " + MAX_LINKS + " links is allowed.");
        }
        List<ProfileLinkDto> normalized = new ArrayList<>();
        for (int i = 0; i < raw.size(); i++) {
            ProfileLinkDto item = raw.get(i);
            if (item == null) {
                continue;
            }
            String type = item.type() != null ? item.type().trim().toUpperCase(Locale.ROOT) : "CUSTOM";
            if (!ALLOWED_LINK_TYPES.contains(type)) {
                throw new BusinessException("LINK_TYPE_INVALID",
                        "Link type must be one of: WEBSITE, SOCIAL, CTA, CUSTOM.");
            }
            String url = requireText(item.url(), "LINK_URL_REQUIRED", "Each link needs a URL.");
            validateSafeUrl(url);
            if (url.length() > MAX_LINK_URL) {
                throw new BusinessException("LINK_URL_TOO_LONG",
                        "Link URLs must be at most " + MAX_LINK_URL + " characters.");
            }
            String label = blankToNull(item.label());
            if (label != null && label.length() > MAX_LINK_LABEL) {
                throw new BusinessException("LINK_LABEL_TOO_LONG",
                        "Link labels must be at most " + MAX_LINK_LABEL + " characters.");
            }
            String platform = blankToNull(item.platform());
            UUID id = item.id() != null ? item.id() : UUID.randomUUID();
            int sortOrder = item.sortOrder() >= 0 ? item.sortOrder() : i;
            normalized.add(new ProfileLinkDto(id, type, label, url, sortOrder, platform));
        }
        normalized.sort((a, b) -> Integer.compare(a.sortOrder(), b.sortOrder()));
        return List.copyOf(normalized);
    }

    static void validateSafeUrl(String url) {
        URI uri;
        try {
            uri = URI.create(url.trim());
        } catch (IllegalArgumentException e) {
            throw new BusinessException("LINK_URL_INVALID", "Link URL is invalid.");
        }
        String scheme = uri.getScheme();
        if (scheme == null || scheme.isBlank()) {
            throw new BusinessException("LINK_URL_INVALID", "Link URL must include http or https.");
        }
        String lower = scheme.toLowerCase(Locale.ROOT);
        if (!"http".equals(lower) && !"https".equals(lower)) {
            throw new BusinessException("LINK_URL_UNSAFE", "Only http and https URLs are allowed.");
        }
    }

    private static String requireText(String value, String code, String message) {
        String trimmed = blankToNull(value);
        if (trimmed == null) {
            throw new BusinessException(code, message);
        }
        return trimmed;
    }

    private static String blankToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }
}
