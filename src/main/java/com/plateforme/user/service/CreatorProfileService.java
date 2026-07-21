package com.plateforme.user.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.plateforme.ecosystem.storage.StorageObjectKeys;
import com.plateforme.ecosystem.storage.StorageService;
import com.plateforme.shared.exception.BusinessException;
import com.plateforme.user.dto.ContactVisibilitySettings;
import com.plateforme.user.dto.CreatorProfileDto;
import com.plateforme.user.dto.FaqItemDto;
import com.plateforme.user.dto.ProfileLinkDto;
import com.plateforme.user.dto.ProfileMediaBlock;
import com.plateforme.user.dto.ProfileServiceDto;
import com.plateforme.user.dto.ProfileStrengthToolDto;
import com.plateforme.user.dto.UpdateCreatorProfileDto;
import com.plateforme.user.entity.CreatorProfile;
import com.plateforme.user.entity.User;
import com.plateforme.user.repository.CreatorProfileRepository;
import com.plateforme.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class CreatorProfileService {

    private final CreatorProfileRepository creatorProfileRepository;
    private final UserRepository userRepository;
    private final CreatorPortfolioService creatorPortfolioService;
    private final StorageService storageService;
    private final CreatorReviewService creatorReviewService;
    private final ObjectMapper objectMapper;

    @Transactional(readOnly = true)
    public CreatorProfileDto getMyProfile(UUID userId) {
        User user = requireCreatorUser(userId);
        CreatorProfile profile = getOrCreateProfile(user);
        long portfolioCount = creatorPortfolioService.countPublicCuratedPosts(userId);
        return toDto(profile, user, portfolioCount);
    }

    @Transactional
    public CreatorProfileDto updateMyProfile(UUID userId, UpdateCreatorProfileDto dto) {
        User user = requireCreatorUser(userId);
        CreatorProfile profile = getOrCreateProfile(user);

        if (dto.bio() != null) profile.setBio(dto.bio());
        if (dto.specialite() != null) profile.setSpecialite(dto.specialite());
        if (dto.contactAddress() != null) profile.setContactAddress(dto.contactAddress());
        if (dto.contactPhone() != null) profile.setContactPhone(dto.contactPhone());
        if (dto.contactEmail() != null) profile.setContactEmail(dto.contactEmail());
        if (dto.availabilityHours() != null) profile.setAvailabilityHours(dto.availabilityHours());
        if (dto.isAvailable() != null) profile.setIsAvailable(dto.isAvailable());
        if (dto.contactVisibility() != null) profile.setContactVisibility(dto.contactVisibility());
        if (dto.studioHeaderLayout() != null) profile.setStudioHeaderLayout(dto.studioHeaderLayout());
        if (dto.studioHeaderContentStyle() != null) profile.setStudioHeaderContentStyle(dto.studioHeaderContentStyle());
        if (dto.studioTabNavAlign() != null) profile.setStudioTabNavAlign(dto.studioTabNavAlign());
        if (dto.coverObjectPositionY() != null) profile.setCoverObjectPositionY(dto.coverObjectPositionY());

        if (dto.whyMeBlocks() != null) {
            profile.setWhyMeBlocks(new ArrayList<>(
                    ProfileStoryFieldsSupport.normalizeBlocks(dto.whyMeBlocks(), userId)));
        }
        if (dto.experienceBlocks() != null) {
            profile.setExperienceBlocks(new ArrayList<>(
                    ProfileStoryFieldsSupport.normalizeBlocks(dto.experienceBlocks(), userId)));
            profile.setYearsOfExperience(
                    ProfileStoryFieldsSupport.normalizeYears(dto.yearsOfExperience()));
        }
        if (dto.strengthsToolsMastered() != null) {
            profile.setStrengthsToolsMastered(new ArrayList<>(
                    ProfileStoryFieldsSupport.normalizeStrengths(dto.strengthsToolsMastered())));
        }

        if (dto.gender() != null) {
            profile.setGender(ProfileExtensionsSupport.normalizeGender(dto.gender()));
        }
        if (dto.spokenLanguages() != null || dto.languages() != null) {
            List<String> merged = ProfileLinksLegacySync.mergeSpokenLanguages(
                    dto.spokenLanguages(), dto.languages());
            profile.setSpokenLanguages(new ArrayList<>(
                    ProfileExtensionsSupport.normalizeSpokenLanguages(merged)));
        }
        if (dto.profileServices() != null) {
            profile.setProfileServices(new ArrayList<>(
                    ProfileExtensionsSupport.normalizeServices(dto.profileServices())));
        }
        if (dto.faqItems() != null) {
            profile.setFaqItems(new ArrayList<>(
                    ProfileExtensionsSupport.normalizeFaqItems(dto.faqItems())));
        }

        applyProfileLinks(profile, dto);

        applyLocation(profile, dto);

        ProfileLinksLegacySync.syncLegacyColumns(profile, objectMapper);

        profile = creatorProfileRepository.save(profile);
        log.debug("Profil créateur mis à jour pour user={}", userId);

        long portfolioCount = creatorPortfolioService.countPublicCuratedPosts(userId);
        return toDto(profile, user, portfolioCount);
    }

    @Transactional
    public CreatorProfileDto uploadCover(UUID userId, MultipartFile file) throws IOException {
        User user = requireCreatorUser(userId);
        CreatorProfile profile = getOrCreateProfile(user);
        String objectKey = StorageObjectKeys.uniqueObjectKey(
                "profiles/public", userId, "cover-" + safeFilename(file));
        String url = storageService.uploadFile(file, objectKey);
        profile.setCoverUrl(url);
        profile = creatorProfileRepository.save(profile);
        log.info("Cover image uploaded for creator user={}", userId);
        long portfolioCount = creatorPortfolioService.countPublicCuratedPosts(userId);
        return toDto(profile, user, portfolioCount);
    }

    @Transactional(readOnly = true)
    public Map<String, Object> getPortfolioSettings(UUID userId) {
        User user = requireCreatorUser(userId);
        CreatorProfile profile = getOrCreateProfile(user);
        return PortfolioSettingsSupport.read(profile);
    }

    @Transactional
    public Map<String, Object> updatePortfolioSettings(UUID userId, Map<String, Object> settings) {
        User user = requireCreatorUser(userId);
        CreatorProfile profile = getOrCreateProfile(user);
        Map<String, Object> normalized = PortfolioSettingsSupport.normalize(settings, objectMapper);
        profile.setPortfolioSettings(new HashMap<>(normalized));
        creatorProfileRepository.save(profile);
        return PortfolioSettingsSupport.read(profile);
    }

    private void applyProfileLinks(CreatorProfile profile, UpdateCreatorProfileDto dto) {
        if (dto.profileLinks() != null) {
            profile.setProfileLinks(new ArrayList<>(
                    ProfileExtensionsSupport.normalizeLinks(dto.profileLinks())));
            return;
        }
        boolean legacyTouched = dto.websiteUrl() != null || dto.socialLinks() != null
                || dto.ctaLabel() != null || dto.ctaUrl() != null;
        if (!legacyTouched) {
            return;
        }
        List<ProfileLinkDto> merged = ProfileLinksLegacySync.mergeLinksFromLegacy(
                profile.getProfileLinks(),
                dto.websiteUrl() != null ? dto.websiteUrl() : profile.getWebsiteUrl(),
                dto.socialLinks() != null ? dto.socialLinks() : profile.getSocialLinks(),
                dto.ctaLabel() != null ? dto.ctaLabel() : profile.getCtaLabel(),
                dto.ctaUrl() != null ? dto.ctaUrl() : profile.getCtaUrl(),
                objectMapper);
        profile.setProfileLinks(new ArrayList<>(ProfileExtensionsSupport.normalizeLinks(merged)));
    }

    private void applyLocation(CreatorProfile profile, UpdateCreatorProfileDto dto) {
        boolean anyLocation = dto.locationCity() != null || dto.locationCountry() != null
                || dto.locationLat() != null || dto.locationLng() != null || dto.timezoneId() != null;
        if (!anyLocation) {
            return;
        }
        if (dto.locationLat() == null || dto.locationLng() == null || dto.timezoneId() == null
                || dto.timezoneId().isBlank()) {
            throw new BusinessException("LOCATION_REQUIRED",
                    "Enable device location to set city, coordinates and timezone.");
        }
        profile.setLocationLat(dto.locationLat());
        profile.setLocationLng(dto.locationLng());
        profile.setTimezoneId(dto.timezoneId().trim());
        profile.setLocationCity(dto.locationCity() != null ? dto.locationCity().trim() : null);
        profile.setLocationCountry(dto.locationCountry() != null ? dto.locationCountry().trim() : null);
    }

    private User requireCreatorUser(UUID userId) {
        User user = userRepository.findByIdAndDeletedAtIsNull(userId)
                .orElseThrow(() -> new BusinessException("USER_NOT_FOUND",
                        "Utilisateur introuvable : " + userId));
        boolean hasCreatorRole = user.getRoles().stream()
                .anyMatch(r -> "ROLE_CREATOR".equals(r.getName()));
        if (!hasCreatorRole) {
            throw new BusinessException("ROLE_REQUIRED",
                    "L'utilisateur doit avoir le rôle CREATOR pour gérer un profil créateur");
        }
        return user;
    }

    private CreatorProfile getOrCreateProfile(User user) {
        return creatorProfileRepository.findByUserId(user.getId())
                .orElseGet(() -> {
                    CreatorProfile newProfile = new CreatorProfile();
                    newProfile.setUser(user);
                    newProfile.setContactVisibility(
                            ContactVisibilitySettings.defaults().toJson(objectMapper));
                    log.info("Création d'un nouveau profil créateur pour user={}", user.getId());
                    return creatorProfileRepository.save(newProfile);
                });
    }

    private CreatorProfileDto toDto(CreatorProfile p, User user, long portfolioCount) {
        List<ProfileLinkDto> links = safeLinks(p.getProfileLinks());
        List<String> spoken = safeSpoken(p.getSpokenLanguages());
        String responseLabel = CreatorResponseTimeService.formatResponseTimeLabel(
                p.getAvgResponseTimeSeconds(), p.getResponseTimeSampleCount());

        return new CreatorProfileDto(
                p.getId(),
                user.getId(),
                user.getFullName(),
                user.getAvatarUrl(),
                p.getCoverUrl(),
                p.getCoverObjectPositionY() != null ? p.getCoverObjectPositionY() : 50,
                p.getBio(),
                p.getSpecialite(),
                p.getWebsiteUrl(),
                p.getSocialLinks(),
                p.getIsVerified(),
                portfolioCount,
                p.getLanguages(),
                p.getCtaLabel(),
                p.getCtaUrl(),
                p.getLocationCity(),
                p.getLocationCountry(),
                p.getLocationLat(),
                p.getLocationLng(),
                p.getTimezoneId(),
                p.getContactAddress(),
                p.getContactPhone(),
                p.getContactEmail(),
                p.getAvailabilityHours(),
                Boolean.TRUE.equals(p.getIsAvailable()),
                p.getContactVisibility() != null
                        ? p.getContactVisibility()
                        : ContactVisibilitySettings.defaults().toJson(objectMapper),
                p.getStudioHeaderLayout() != null ? p.getStudioHeaderLayout() : "BANNER",
                p.getStudioHeaderContentStyle() != null ? p.getStudioHeaderContentStyle() : "DEFAULT",
                p.getStudioTabNavAlign() != null ? p.getStudioTabNavAlign() : "LEFT",
                safeBlocks(p.getWhyMeBlocks()),
                safeBlocks(p.getExperienceBlocks()),
                p.getYearsOfExperience(),
                safeStrengths(p.getStrengthsToolsMastered()),
                creatorReviewService.getReputation(user.getId(), 5),
                p.getProfileVisits() != null ? p.getProfileVisits().longValue() : 0L,
                p.getGender(),
                spoken,
                safeServices(p.getProfileServices()),
                safeFaq(p.getFaqItems()),
                links,
                user.getCreatedAt(),
                responseLabel,
                p.getResponseTimeSampleCount()
        );
    }

    private static List<ProfileMediaBlock> safeBlocks(List<ProfileMediaBlock> blocks) {
        return blocks != null ? blocks : List.of();
    }

    private static List<ProfileStrengthToolDto> safeStrengths(List<ProfileStrengthToolDto> strengths) {
        return strengths != null ? strengths : List.of();
    }

    private static List<String> safeSpoken(List<String> spoken) {
        return spoken != null ? spoken : List.of();
    }

    private static List<ProfileServiceDto> safeServices(List<ProfileServiceDto> services) {
        return services != null ? services : List.of();
    }

    private static List<FaqItemDto> safeFaq(List<FaqItemDto> faq) {
        return faq != null ? faq : List.of();
    }

    private static List<ProfileLinkDto> safeLinks(List<ProfileLinkDto> links) {
        return links != null ? links : List.of();
    }

    private static String safeFilename(MultipartFile file) {
        String name = file.getOriginalFilename();
        if (name == null || name.isBlank()) {
            return "cover.jpg";
        }
        return name.replaceAll("[^a-zA-Z0-9._-]", "_");
    }
}
