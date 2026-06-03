package com.plateforme.marketplace.controller;

import com.plateforme.marketplace.dto.ContentPostResponse;
import com.plateforme.marketplace.dto.CreatorProfileResponse;
import com.plateforme.marketplace.service.ContentPostService;
import com.plateforme.marketplace.service.MarketplaceService;
import com.plateforme.shared.dto.PagedResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/marketplace")
@RequiredArgsConstructor
@Slf4j
@Tag(name = "Marketplace", description = "Marketplace publique (GET sans auth)")
public class MarketplaceController {

    private final MarketplaceService marketplaceService;
    private final ContentPostService contentPostService;

    @Operation(summary = "Lister les créateurs",
            security = @SecurityRequirement(name = "bearerAuth"))
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Liste paginée")
    })
    @GetMapping("/creators")
    public ResponseEntity<PagedResponse<CreatorProfileResponse>> getCreators(
            @RequestParam(required = false) String niche,
            @RequestParam(required = false) Boolean verified,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            Authentication authentication) {
        Pageable pageable = PageRequest.of(page, size);
        boolean authenticated = isAuthenticatedUser(authentication);
        return ResponseEntity.ok(PagedResponse.fromPage(
                marketplaceService.getCreators(niche, verified, authenticated, pageable)));
    }

    @Operation(summary = "Rechercher des créateurs",
            security = @SecurityRequirement(name = "bearerAuth"))
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Résultats paginés")
    })
    @GetMapping("/creators/search")
    public ResponseEntity<PagedResponse<CreatorProfileResponse>> searchCreators(
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            Authentication authentication) {
        Pageable pageable = PageRequest.of(page, size);
        boolean authenticated = isAuthenticatedUser(authentication);
        return ResponseEntity.ok(PagedResponse.fromPage(
                marketplaceService.searchCreators(q, authenticated, pageable)));
    }

    @Operation(summary = "Profil public créateur",
            security = @SecurityRequirement(name = "bearerAuth"))
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Profil créateur"),
            @ApiResponse(responseCode = "404", description = "Créateur introuvable")
    })
    @GetMapping("/creators/{id}")
    public ResponseEntity<CreatorProfileResponse> getCreatorPublicProfile(
            @PathVariable UUID id,
            Authentication authentication) {
        boolean authenticated = isAuthenticatedUser(authentication);
        return ResponseEntity.ok(marketplaceService.getCreatorPublicProfile(id, authenticated));
    }

    @Operation(summary = "Contenus publics")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Liste paginée")
    })
    @GetMapping("/contents")
    public ResponseEntity<PagedResponse<ContentPostResponse>> getPublicContents(
            @RequestParam(required = false) String genre,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        Pageable pageable = PageRequest.of(page, size);
        return ResponseEntity.ok(PagedResponse.fromPage(
                contentPostService.getPublicPosts(genre, q, pageable)));
    }

    private boolean isAuthenticatedUser(Authentication authentication) {
        return authentication != null
                && authentication.isAuthenticated()
                && authentication.getPrincipal() instanceof com.plateforme.user.entity.User;
    }
}
