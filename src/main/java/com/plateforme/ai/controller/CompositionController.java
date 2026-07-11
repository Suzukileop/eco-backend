package com.plateforme.ai.controller;

import com.plateforme.ai.dto.CompositionResponse;
import com.plateforme.ai.dto.CreateCompositionRequest;
import com.plateforme.ai.dto.ExportCompositionRequest;
import com.plateforme.ai.dto.ExportStatusResponse;
import com.plateforme.ai.dto.SaveCompositionRequest;
import com.plateforme.ai.dto.UploadAssetResponse;
import com.plateforme.ai.service.CompositionService;
import com.plateforme.user.entity.User;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/compositions")
@RequiredArgsConstructor
@Tag(name = "Compositions", description = "Gestion des compositions vidéo de l'éditeur")
@PreAuthorize("hasAnyRole('CLIENT','CREATOR')")
public class CompositionController {

    private final CompositionService compositionService;

    @Operation(summary = "Créer une nouvelle composition liée à une analyse")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Composition créée"),
            @ApiResponse(responseCode = "400", description = "Requête invalide ou analyse introuvable"),
            @ApiResponse(responseCode = "403", description = "Accès refusé")
    })
    @PostMapping
    public ResponseEntity<CompositionResponse> createComposition(
            @Valid @RequestBody CreateCompositionRequest request) {
        CompositionResponse response = compositionService.createComposition(currentUserId(), request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @Operation(summary = "Récupérer le détail d'une composition")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Composition trouvée"),
            @ApiResponse(responseCode = "404", description = "Composition introuvable")
    })
    @GetMapping("/{id}")
    public ResponseEntity<CompositionResponse> getComposition(@PathVariable UUID id) {
        return ResponseEntity.ok(compositionService.getComposition(id, currentUserId()));
    }

    @Operation(summary = "Sauvegarder / mettre à jour une composition")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Composition mise à jour"),
            @ApiResponse(responseCode = "400", description = "Données invalides"),
            @ApiResponse(responseCode = "404", description = "Composition introuvable")
    })
    @PutMapping("/{id}")
    public ResponseEntity<CompositionResponse> saveComposition(
            @PathVariable UUID id,
            @Valid @RequestBody SaveCompositionRequest request) {
        return ResponseEntity.ok(compositionService.saveComposition(id, currentUserId(), request));
    }

    @Operation(summary = "Lister toutes mes compositions")
    @ApiResponse(responseCode = "200", description = "Liste des compositions de l'utilisateur")
    @GetMapping
    public ResponseEntity<List<CompositionResponse>> listCompositions() {
        return ResponseEntity.ok(compositionService.listCompositions(currentUserId()));
    }

    @Operation(summary = "Uploader un asset (audio, image ou vidéo) pour une composition")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Asset uploadé"),
            @ApiResponse(responseCode = "400", description = "Fichier invalide ou trop volumineux"),
            @ApiResponse(responseCode = "404", description = "Composition introuvable")
    })
    @PostMapping(value = "/{id}/assets", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<UploadAssetResponse> uploadAsset(
            @PathVariable UUID id,
            @RequestPart("file") MultipartFile file) {
        UploadAssetResponse response = compositionService.uploadAsset(id, currentUserId(), file);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @Operation(summary = "Démarrer l'export de la composition en vidéo")
    @ApiResponses({
            @ApiResponse(responseCode = "202", description = "Export démarré"),
            @ApiResponse(responseCode = "404", description = "Composition introuvable")
    })
    @PostMapping("/{id}/export")
    public ResponseEntity<ExportStatusResponse> exportComposition(
            @PathVariable UUID id,
            @RequestBody(required = false) ExportCompositionRequest request) {
        ExportStatusResponse response = compositionService.startExport(id, currentUserId(), request);
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(response);
    }

    @Operation(summary = "Récupérer le statut d'un export en cours")
    @ApiResponse(responseCode = "200", description = "Statut de l'export")
    @GetMapping("/{id}/export-status")
    public ResponseEntity<ExportStatusResponse> getExportStatus(@PathVariable UUID id) {
        return ResponseEntity.ok(compositionService.getExportStatus(id, currentUserId()));
    }

    private static UUID currentUserId() {
        User user = (User) SecurityContextHolder.getContext().getAuthentication().getPrincipal();
        return user.getId();
    }
}
