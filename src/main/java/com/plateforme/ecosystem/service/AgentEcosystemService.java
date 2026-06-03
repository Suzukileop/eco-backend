package com.plateforme.ecosystem.service;

import com.plateforme.ecosystem.dto.AgentProposeDto;
import com.plateforme.ecosystem.dto.NicheRequestResponse;
import com.plateforme.ecosystem.entity.NicheRequest;
import com.plateforme.ecosystem.entity.NicheStatus;
import com.plateforme.ecosystem.repository.NicheRequestRepository;
import com.plateforme.ecosystem.storage.StorageService;
import com.plateforme.scheduler.repository.ScheduledConfigRepository;
import com.plateforme.shared.exception.BusinessException;
import com.plateforme.shared.service.NotificationService;
import com.plateforme.user.entity.User;
import com.plateforme.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDateTime;
import java.util.Objects;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
@Transactional
public class AgentEcosystemService {

    private static final long MAX_DEMO_BYTES = 500L * 1024 * 1024;

    private final NicheRequestRepository nicheRequestRepository;
    private final UserRepository userRepository;
    private final NotificationService notificationService;
    private final EcosystemService ecosystemService;
    private final StorageService storageService;
    private final ScheduledConfigRepository scheduledConfigRepository;

    @Transactional(readOnly = true)
    public Page<NicheRequestResponse> getPendingRequests(Pageable pageable) {
        return nicheRequestRepository
                .findByStatusAndBotConfirmedIsTrueOrderByCreatedAtAsc(NicheStatus.PENDING, pageable)
                .map(n -> ecosystemService.toResponse(n,
                        scheduledConfigRepository.findByNicheRequest_Id(n.getId()).orElse(null)));
    }

    @Transactional(readOnly = true)
    public NicheRequestResponse getRequestForAgent(UUID requestId) {
        NicheRequest nr = nicheRequestRepository.findById(requestId)
                .orElseThrow(() -> new BusinessException("NICHE_REQUEST_NOT_FOUND",
                        "Demande introuvable : " + requestId));
        return ecosystemService.toResponse(nr,
                scheduledConfigRepository.findByNicheRequest_Id(nr.getId()).orElse(null));
    }

    public NicheRequestResponse proposeModel(UUID requestId, UUID agentId, AgentProposeDto dto) {
        NicheRequest nr = nicheRequestRepository.findById(requestId)
                .orElseThrow(() -> new BusinessException("NICHE_REQUEST_NOT_FOUND",
                        "Demande introuvable : " + requestId));

        if (nr.getStatus() != NicheStatus.PENDING || !Boolean.TRUE.equals(nr.getBotConfirmed())) {
            throw new BusinessException("NICHE_REQUEST_INVALID_STATE",
                    "Proposition impossible : la demande doit être PENDING avec bot confirmé");
        }

        User agent = userRepository.findByIdAndDeletedAtIsNull(agentId)
                .orElseThrow(() -> new BusinessException("USER_NOT_FOUND", "Agent introuvable : " + agentId));

        nr.setAgent(agent);
        nr.setDemoContentUrl(dto.demoContentUrl().trim());
        nr.setAgentNotes(dto.agentNotes());
        nr.setStatus(NicheStatus.PROPOSED);
        nr.setProposedAt(LocalDateTime.now());
        nicheRequestRepository.save(nr);

        notificationService.createAndSend(
                nr.getClient().getId(),
                "DEMO_READY",
                "Modèle de validation prêt",
                "Votre modèle de validation est prêt !",
                "BOTH",
                requestId
        );

        log.info("Agent={} a proposé un modèle pour nicheRequest={}", agentId, requestId);

        return ecosystemService.toResponse(nr,
                scheduledConfigRepository.findByNicheRequest_Id(nr.getId()).orElse(null));
    }

    public String uploadDemoContent(UUID requestId, UUID agentId, MultipartFile file) {
        User agent = userRepository.findByIdAndDeletedAtIsNull(agentId)
                .orElseThrow(() -> new BusinessException("USER_NOT_FOUND", "Utilisateur introuvable"));

        boolean allowedRole = agent.getRoles().stream()
                .anyMatch(r -> Objects.equals(r.getName(), "ROLE_AGENT") || Objects.equals(r.getName(), "ROLE_ADMIN"));
        if (!allowedRole) {
            throw new BusinessException("AGENT_ROLE_REQUIRED", "Rôle agent ou admin requis");
        }

        if (file == null || file.isEmpty()) {
            throw new BusinessException("FILE_REQUIRED", "Fichier requis");
        }
        if (file.getSize() > MAX_DEMO_BYTES) {
            throw new BusinessException("FILE_TOO_LARGE", "Taille maximale 500 Mo");
        }

        NicheRequest nr = nicheRequestRepository.findById(requestId)
                .orElseThrow(() -> new BusinessException("NICHE_REQUEST_NOT_FOUND",
                        "Demande introuvable : " + requestId));

        if (nr.getStatus() != NicheStatus.PENDING || !Boolean.TRUE.equals(nr.getBotConfirmed())) {
            throw new BusinessException("NICHE_REQUEST_INVALID_STATE",
                    "Upload démo impossible dans cet état");
        }

        String ct = file.getContentType() != null ? file.getContentType() : "application/octet-stream";
        String key = "demos/" + requestId + "/" + UUID.randomUUID() + "-"
                + Objects.requireNonNullElse(file.getOriginalFilename(), "demo.bin");
        try {
            String url = storageService.uploadPublicFile(key, file.getInputStream(), file.getSize(), ct);
            nr.setDemoContentUrl(url);
            nicheRequestRepository.save(nr);
            return url;
        } catch (Exception e) {
            log.error("Upload démo échoué : {}", e.getMessage());
            throw new BusinessException("UPLOAD_FAILED", "Impossible d'enregistrer le fichier de démonstration");
        }
    }

    public String uploadModelVideo(UUID requestId, UUID agentId, MultipartFile file) {
        User agent = userRepository.findByIdAndDeletedAtIsNull(agentId)
                .orElseThrow(() -> new BusinessException("USER_NOT_FOUND", "Utilisateur introuvable"));

        boolean allowedRole = agent.getRoles().stream()
                .anyMatch(r -> Objects.equals(r.getName(), "ROLE_AGENT") || Objects.equals(r.getName(), "ROLE_ADMIN"));
        if (!allowedRole) {
            throw new BusinessException("AGENT_ROLE_REQUIRED", "Rôle agent ou admin requis");
        }

        if (file == null || file.isEmpty()) {
            throw new BusinessException("FILE_REQUIRED", "Fichier requis");
        }

        NicheRequest nr = nicheRequestRepository.findById(requestId)
                .orElseThrow(() -> new BusinessException("NICHE_REQUEST_NOT_FOUND",
                        "Demande introuvable : " + requestId));

        String key = "models/" + requestId + "/" + UUID.randomUUID() + ".mp4";
        try {
            String url = storageService.uploadFile(file, key);
            nr.setModelVideoUrl(url);
            nicheRequestRepository.save(nr);
            log.info("Vidéo modèle uploadée requestId={} url={}", requestId, url);
            return url;
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            log.error("Upload vidéo modèle échoué : {}", e.getMessage());
            throw new BusinessException("UPLOAD_FAILED", "Impossible d'enregistrer la vidéo modèle");
        }
    }
}
