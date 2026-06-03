package com.plateforme.user.service;

import com.plateforme.shared.exception.BusinessException;
import com.plateforme.user.dto.CreatorProfileDto;
import com.plateforme.user.dto.UpdateCreatorProfileDto;
import com.plateforme.user.entity.CreatorProfile;
import com.plateforme.user.entity.User;
import com.plateforme.marketplace.repository.ContentPostRepository;
import com.plateforme.user.repository.CreatorProfileRepository;
import com.plateforme.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class CreatorProfileService {

    private final CreatorProfileRepository creatorProfileRepository;
    private final UserRepository userRepository;
    private final ContentPostRepository contentPostRepository;

    @Transactional(readOnly = true)
    public CreatorProfileDto getMyProfile(UUID userId) {
        CreatorProfile profile = creatorProfileRepository.findByUserId(userId)
                .orElseThrow(() -> new BusinessException("CREATOR_PROFILE_NOT_FOUND",
                        "Profil créateur introuvable pour l'utilisateur : " + userId));
        long portfolioCount = contentPostRepository.countByCreator_Id(userId);
        return toDto(profile, portfolioCount);
    }

    @Transactional
    public CreatorProfileDto updateMyProfile(UUID userId, UpdateCreatorProfileDto dto) {
        User user = userRepository.findByIdAndDeletedAtIsNull(userId)
                .orElseThrow(() -> new BusinessException("USER_NOT_FOUND",
                        "Utilisateur introuvable : " + userId));

        boolean hasCreatorRole = user.getRoles().stream()
                .anyMatch(r -> "ROLE_CREATOR".equals(r.getName()));
        if (!hasCreatorRole) {
            throw new BusinessException("ROLE_REQUIRED",
                    "L'utilisateur doit avoir le rôle CREATOR pour gérer un profil créateur");
        }

        CreatorProfile profile = creatorProfileRepository.findByUserId(userId)
                .orElseGet(() -> {
                    CreatorProfile newProfile = new CreatorProfile();
                    newProfile.setUser(user);
                    log.info("Création d'un nouveau profil créateur pour user={}", userId);
                    return newProfile;
                });

        if (dto.bio() != null) {
            profile.setBio(dto.bio());
        }
        if (dto.niche() != null) {
            profile.setNiche(dto.niche());
        }
        if (dto.websiteUrl() != null) {
            profile.setWebsiteUrl(dto.websiteUrl());
        }
        if (dto.socialLinks() != null) {
            profile.setSocialLinks(dto.socialLinks());
        }

        profile = creatorProfileRepository.save(profile);
        log.debug("Profil créateur mis à jour pour user={}", userId);

        long portfolioCount = contentPostRepository.countByCreator_Id(userId);
        return toDto(profile, portfolioCount);
    }

    private CreatorProfileDto toDto(CreatorProfile p, long portfolioCount) {
        return new CreatorProfileDto(
                p.getId(),
                p.getUser().getId(),
                p.getBio(),
                p.getNiche(),
                p.getWebsiteUrl(),
                p.getSocialLinks(),
                p.getIsVerified(),
                portfolioCount
        );
    }
}
