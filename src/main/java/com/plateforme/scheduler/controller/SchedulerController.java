package com.plateforme.scheduler.controller;

import com.plateforme.scheduler.dto.NicheRefDto;
import com.plateforme.scheduler.dto.ScheduledConfigDto;
import com.plateforme.scheduler.dto.ScheduledPostRequest;
import com.plateforme.scheduler.dto.ScheduledPostResponse;
import com.plateforme.scheduler.service.SchedulerEcosystemService;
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

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/scheduler")
@RequiredArgsConstructor
@Slf4j
@Tag(name = "Scheduler", description = "Planification écosystème (client)")
@PreAuthorize("hasRole('CLIENT')")
public class SchedulerController {

    private final SchedulerEcosystemService schedulerEcosystemService;

    @Operation(summary = "Lire la configuration de planning pour une demande niche")
    @GetMapping("/config/{requestId}")
    public ResponseEntity<ScheduledConfigDto> getConfig(@PathVariable UUID requestId) {
        UUID clientId = getCurrentUserId();
        return ResponseEntity.ok(schedulerEcosystemService.getMyScheduledConfig(clientId, requestId));
    }

    @Operation(summary = "Mettre à jour la configuration de planning")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Config mise à jour"),
            @ApiResponse(responseCode = "400", description = "Données invalides")
    })
    @PutMapping("/config/{requestId}")
    public ResponseEntity<ScheduledConfigDto> updateConfig(
            @PathVariable UUID requestId,
            @Valid @RequestBody ScheduledConfigDto body) {
        UUID clientId = getCurrentUserId();
        return ResponseEntity.ok(schedulerEcosystemService.updateScheduledConfig(clientId, requestId, body));
    }

    @Operation(summary = "Planifier une publication manuelle")
    @PostMapping("/posts")
    public ResponseEntity<ScheduledPostResponse> schedulePost(@Valid @RequestBody ScheduledPostRequest request) {
        UUID clientId = getCurrentUserId();
        ScheduledPostResponse body = schedulerEcosystemService.scheduleManualPost(clientId, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(body);
    }

    @Operation(summary = "Lister mes publications planifiées")
    @GetMapping("/posts")
    public ResponseEntity<PagedResponse<ScheduledPostResponse>> getMyPosts(
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size) {
        UUID clientId = getCurrentUserId();
        Pageable pageable = PageRequest.of(page, size);
        return ResponseEntity.ok(PagedResponse.fromPage(
                schedulerEcosystemService.getMyPosts(clientId, status, pageable)));
    }

    @Operation(summary = "Annuler une publication planifiée")
    @DeleteMapping("/posts/{id}")
    public ResponseEntity<Void> cancelPost(@PathVariable UUID id) {
        UUID clientId = getCurrentUserId();
        schedulerEcosystemService.cancelPost(clientId, id);
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "Niches actives (codes MCT) pour le client")
    @GetMapping("/niches-validated")
    public ResponseEntity<List<NicheRefDto>> getActiveNiches() {
        UUID clientId = getCurrentUserId();
        return ResponseEntity.ok(schedulerEcosystemService.getValidatedNichesForClient(clientId));
    }

    private UUID getCurrentUserId() {
        User user = (User) SecurityContextHolder.getContext().getAuthentication().getPrincipal();
        return user.getId();
    }
}
