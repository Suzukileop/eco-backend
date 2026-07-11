package com.plateforme.user.service;

import com.plateforme.shared.exception.BusinessException;
import com.plateforme.user.dto.FaqItemDto;
import com.plateforme.user.dto.ProfileLinkDto;
import com.plateforme.user.dto.ProfileServiceDto;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ProfileExtensionsSupportTest {

    @Test
    @DisplayName("normalizeFaqItems enforces max 5 items")
    void normalizeFaqItems_maxFive() {
        List<FaqItemDto> items = List.of(
                faq(0), faq(1), faq(2), faq(3), faq(4), faq(5)
        );
        assertThrows(BusinessException.class, () -> ProfileExtensionsSupport.normalizeFaqItems(items));
    }

    @Test
    @DisplayName("normalizeServices enforces max 8 items")
    void normalizeServices_maxEight() {
        List<ProfileServiceDto> items = List.of(
                service(0), service(1), service(2), service(3),
                service(4), service(5), service(6), service(7), service(8)
        );
        assertThrows(BusinessException.class, () -> ProfileExtensionsSupport.normalizeServices(items));
    }

    @Test
    @DisplayName("normalizeLinks enforces max 10 items and rejects unsafe URLs")
    void normalizeLinks_limitsAndValidates() {
        List<ProfileLinkDto> tooMany = List.of(
                link(0), link(1), link(2), link(3), link(4),
                link(5), link(6), link(7), link(8), link(9), link(10)
        );
        assertThrows(BusinessException.class, () -> ProfileExtensionsSupport.normalizeLinks(tooMany));

        assertThrows(BusinessException.class, () -> ProfileExtensionsSupport.normalizeLinks(List.of(
                new ProfileLinkDto(UUID.randomUUID(), "WEBSITE", "Site", "javascript:alert(1)", 0, null)
        )));
    }

    @Test
    @DisplayName("normalizeSpokenLanguages deduplicates case and accent variants")
    void normalizeSpokenLanguages_dedupes() {
        List<String> result = ProfileExtensionsSupport.normalizeSpokenLanguages(
                List.of(" Français ", "Français", "FRANCAIS", "English", " english ")
        );
        assertEquals(List.of("Français", "English"), result);
    }

    @Test
    @DisplayName("normalizeGender maps Homme and Femme variants")
    void normalizeGender_mapsVariants() {
        assertNull(ProfileExtensionsSupport.normalizeGender("   "));
        assertNull(ProfileExtensionsSupport.normalizeGender("they/them"));
        assertEquals("Homme", ProfileExtensionsSupport.normalizeGender(" homme "));
        assertEquals("Femme", ProfileExtensionsSupport.normalizeGender("FEMME"));
    }

    private static FaqItemDto faq(int order) {
        return new FaqItemDto(UUID.randomUUID(), order, "Q" + order, "A" + order);
    }

    private static ProfileServiceDto service(int order) {
        return new ProfileServiceDto(UUID.randomUUID(), order, "Service " + order, "Desc", 1000, "3 days");
    }

    private static ProfileLinkDto link(int order) {
        return new ProfileLinkDto(
                UUID.randomUUID(), "CUSTOM", "Link " + order, "https://example.com/" + order, order, null);
    }
}
