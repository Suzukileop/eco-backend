package com.plateforme.marketplace.controller;

import com.plateforme.marketplace.dto.ContentPostRequest;
import com.plateforme.marketplace.dto.ContentPostResponse;
import com.plateforme.marketplace.service.ContentPostService;
import com.plateforme.shared.dto.PagedResponse;
import com.plateforme.user.entity.User;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/creator/content")
@RequiredArgsConstructor
@Slf4j
@Tag(name = "Creator Content", description = "Portfolio créateur")
public class ContentPostController {

    private final ContentPostService contentPostService;

    @Operation(summary = "Publier un contenu portfolio")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Contenu créé"),
            @ApiResponse(responseCode = "400", description = "Données invalides"),
            @ApiResponse(responseCode = "403", description = "Accès refusé")
    })
    @PostMapping
    @PreAuthorize("hasRole('CREATOR')")
    public ResponseEntity<ContentPostResponse> createPost(@Valid @RequestBody ContentPostRequest request) {
        UUID creatorId = getCurrentUserId();
        ContentPostResponse body = contentPostService.createPost(creatorId, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(body);
    }

    @Operation(summary = "Lister mes contenus")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Liste paginée"),
            @ApiResponse(responseCode = "403", description = "Accès refusé")
    })
    @GetMapping
    @PreAuthorize("hasRole('CREATOR')")
    public ResponseEntity<PagedResponse<ContentPostResponse>> getMyPosts(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        UUID creatorId = getCurrentUserId();
        Pageable pageable = PageRequest.of(page, size);
        return ResponseEntity.ok(PagedResponse.fromPage(contentPostService.getMyPosts(creatorId, pageable)));
    }

    @Operation(summary = "Supprimer un contenu (soft delete)")
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "Suppression effectuée"),
            @ApiResponse(responseCode = "403", description = "Accès refusé"),
            @ApiResponse(responseCode = "404", description = "Contenu introuvable")
    })
    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('CREATOR')")
    public ResponseEntity<Void> deletePost(@PathVariable UUID id) {
        UUID creatorId = getCurrentUserId();
        contentPostService.deletePost(creatorId, id);
        return ResponseEntity.noContent().build();
    }

    private UUID getCurrentUserId() {
        User user = (User) SecurityContextHolder.getContext().getAuthentication().getPrincipal();
        return user.getId();
    }
}
