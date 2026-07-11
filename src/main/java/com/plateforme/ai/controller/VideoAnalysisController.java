package com.plateforme.ai.controller;

import com.plateforme.ai.dto.AnalyzeUrlRequest;
import com.plateforme.ai.dto.GenerateSegmentImagesRequest;
import com.plateforme.ai.dto.GenerateTextVariantsRequest;
import com.plateforme.ai.dto.GenerateVideoRequest;
import com.plateforme.ai.dto.SegmentResponse;
import com.plateforme.ai.dto.VideoAnalysisResponse;
import com.plateforme.ai.service.VideoAnalysisService;
import com.plateforme.shared.dto.PagedResponse;
import com.plateforme.user.entity.User;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.UUID;

@RestController
@RequestMapping("/api/templates")
@RequiredArgsConstructor
@Tag(name = "Templates", description = "Analyse vidéo IA — templates réutilisables")
@PreAuthorize("hasAnyRole('CLIENT','CREATOR')")
public class VideoAnalysisController {

    private final VideoAnalysisService videoAnalysisService;

    @Operation(summary = "Lancer une analyse à partir d'une URL vidéo")
    @ApiResponses({
            @ApiResponse(responseCode = "202", description = "Analyse démarrée"),
            @ApiResponse(responseCode = "400", description = "Crédits insuffisants ou URL invalide")
    })
    @PostMapping("/analyze/url")
    public ResponseEntity<VideoAnalysisResponse> analyzeFromUrl(@Valid @RequestBody AnalyzeUrlRequest request) {
        UUID userId = currentUserId();
        VideoAnalysisResponse response = videoAnalysisService.startAnalysis(
                userId, request.videoUrl(), request.imagesPerSegment());
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(response);
    }

    @Operation(summary = "Uploader une vidéo MP4 et lancer l'analyse")
    @ApiResponses({
            @ApiResponse(responseCode = "202", description = "Upload et analyse démarrés"),
            @ApiResponse(responseCode = "400", description = "Fichier invalide ou crédits insuffisants")
    })
    @PostMapping(value = "/analyze/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<VideoAnalysisResponse> analyzeFromUpload(
            @RequestPart("file") MultipartFile file,
            @RequestParam(value = "imagesPerSegment", required = false) Integer imagesPerSegment) {
        UUID userId = currentUserId();
        VideoAnalysisResponse response = videoAnalysisService.uploadAndStartAnalysis(
                userId, file, imagesPerSegment);
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(response);
    }

    @Operation(summary = "Lister mes analyses")
    @GetMapping("/analyses")
    public ResponseEntity<PagedResponse<VideoAnalysisResponse>> getMyAnalyses(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        Pageable pageable = PageRequest.of(page, size);
        return ResponseEntity.ok(videoAnalysisService.getMyAnalyses(currentUserId(), pageable));
    }

    @Operation(summary = "Détail d'une analyse (polling)")
    @GetMapping("/analyses/{id}")
    public ResponseEntity<VideoAnalysisResponse> getAnalysis(@PathVariable UUID id) {
        return ResponseEntity.ok(videoAnalysisService.getAnalysis(currentUserId(), id));
    }

    @Operation(summary = "Générer des variantes du texte global via DeepSeek (3 crédits / variante)")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Variantes générées"),
            @ApiResponse(responseCode = "400", description = "Crédits insuffisants ou analyse non terminée")
    })
    @PostMapping("/analyses/{id}/text-variants")
    public ResponseEntity<VideoAnalysisResponse> generateTextVariants(
            @PathVariable UUID id,
            @Valid @RequestBody GenerateTextVariantsRequest request) {
        String theme = request.theme() != null ? request.theme().trim() : null;
        if (theme != null && theme.isBlank()) {
            theme = null;
        }
        return ResponseEntity.ok(videoAnalysisService.generateTextVariants(
                currentUserId(), id, request.variantCount(), theme));
    }

    @Operation(summary = "Régénérer les images d'un segment (-5 crédits)")
    @PostMapping("/segments/{id}/regenerate-images")
    public ResponseEntity<SegmentResponse> regenerateImages(@PathVariable UUID id) {
        return ResponseEntity.ok(videoAnalysisService.regenerateSegmentImages(currentUserId(), id));
    }

    @Operation(summary = "Générer des images depuis un prompt (3 crédits / image)")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Images générées et ajoutées au segment"),
            @ApiResponse(responseCode = "400", description = "Crédits insuffisants ou paramètres invalides")
    })
    @PostMapping("/segments/{id}/generate-images")
    public ResponseEntity<SegmentResponse> generateImages(
            @PathVariable UUID id,
            @Valid @RequestBody GenerateSegmentImagesRequest request) {
        return ResponseEntity.ok(
                videoAnalysisService.generateSegmentImages(currentUserId(), id, request));
    }

    @Operation(summary = "Générer un fond vidéo animé (-20 crédits)")
    @ApiResponses({
            @ApiResponse(responseCode = "202", description = "Génération démarrée en arrière-plan"),
            @ApiResponse(responseCode = "400", description = "Crédits insuffisants ou durée invalide")
    })
    @PostMapping("/segments/{id}/generate-video")
    public ResponseEntity<SegmentResponse> generateVideo(
            @PathVariable UUID id,
            @Valid @RequestBody GenerateVideoRequest request) {
        SegmentResponse response = videoAnalysisService.generateVideoBackground(
                currentUserId(), id, request.durationSeconds(), request.videoPrompt(), request.aspectRatio());
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(response);
    }

    private static UUID currentUserId() {
        User user = (User) SecurityContextHolder.getContext().getAuthentication().getPrincipal();
        return user.getId();
    }
}
