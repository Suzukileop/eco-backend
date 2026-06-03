package com.plateforme.user.controller;

import com.plateforme.user.dto.CreatorProfileDto;
import com.plateforme.user.dto.UpdateCreatorProfileDto;
import com.plateforme.user.entity.User;
import com.plateforme.user.service.CreatorProfileService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/creator")
@RequiredArgsConstructor
@Slf4j
@Tag(name = "Creator Profile", description = "Gestion du profil créateur de contenu")
public class CreatorProfileController {

    private final CreatorProfileService creatorProfileService;

    @Operation(summary = "Consulter mon profil créateur")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Profil retourné"),
            @ApiResponse(responseCode = "403", description = "Accès refusé"),
            @ApiResponse(responseCode = "404", description = "Profil introuvable")
    })
    @GetMapping("/profile")
    @PreAuthorize("hasRole('CREATOR')")
    public ResponseEntity<CreatorProfileDto> getMyProfile() {
        UUID userId = getCurrentUserId();
        return ResponseEntity.ok(creatorProfileService.getMyProfile(userId));
    }

    @Operation(summary = "Mettre à jour mon profil créateur",
            description = "Crée le profil s'il n'existe pas encore, puis le met à jour.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Profil mis à jour"),
            @ApiResponse(responseCode = "400", description = "Données invalides"),
            @ApiResponse(responseCode = "403", description = "Accès refusé")
    })
    @PutMapping("/profile")
    @PreAuthorize("hasRole('CREATOR')")
    public ResponseEntity<CreatorProfileDto> updateMyProfile(
            @Valid @RequestBody UpdateCreatorProfileDto dto) {
        UUID userId = getCurrentUserId();
        return ResponseEntity.ok(creatorProfileService.updateMyProfile(userId, dto));
    }

    private UUID getCurrentUserId() {
        User user = (User) SecurityContextHolder.getContext().getAuthentication().getPrincipal();
        return user.getId();
    }
}
