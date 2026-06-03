package com.plateforme.ai.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.plateforme.ai.dto.CompositionResponse;
import com.plateforme.ai.dto.CreateCompositionRequest;
import com.plateforme.ai.dto.SaveCompositionRequest;
import com.plateforme.ai.entity.Composition;
import com.plateforme.ai.entity.VideoAnalysis;
import com.plateforme.ai.repository.CompositionRepository;
import com.plateforme.ai.repository.VideoAnalysisRepository;
import com.plateforme.shared.exception.BusinessException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CompositionServiceTest {

    @Mock
    private CompositionRepository compositionRepository;

    @Mock
    private com.plateforme.ai.repository.CompositionAssetRepository compositionAssetRepository;

    @Mock
    private VideoAnalysisRepository videoAnalysisRepository;

    @Mock
    private com.plateforme.ecosystem.storage.StorageService storageService;

    @Spy
    private ObjectMapper objectMapper = new ObjectMapper();

    @InjectMocks
    private CompositionService compositionService;

    private UUID userId;
    private UUID analysisId;
    private UUID compositionId;
    private VideoAnalysis analysis;
    private Composition composition;

    @BeforeEach
    void setUp() {
        userId = UUID.randomUUID();
        analysisId = UUID.randomUUID();
        compositionId = UUID.randomUUID();

        analysis = new VideoAnalysis();

        composition = new Composition();
        composition.setId(compositionId);
        composition.setUserId(userId);
        composition.setAnalysisId(analysisId);
        composition.setTitle("Ma composition");
        composition.setFormat("9:16");
        composition.setCompositionJson("{}");
        composition.setDurationSeconds(0.0);
        composition.setExportStatus("idle");
        composition.setCreditsUsed(0);
        composition.setCreatedAt(LocalDateTime.now());
        composition.setUpdatedAt(LocalDateTime.now());
    }

    @Test
    @DisplayName("createComposition — analyse existante → composition créée")
    void createComposition_analysisExists_returnsResponse() {
        when(videoAnalysisRepository.findByIdAndUser_Id(analysisId, userId))
                .thenReturn(Optional.of(analysis));
        when(compositionRepository.save(any(Composition.class))).thenReturn(composition);

        CompositionResponse response = compositionService.createComposition(
                userId,
                new CreateCompositionRequest(analysisId.toString(), "Ma composition", "9:16")
        );

        assertThat(response).isNotNull();
        assertThat(response.id()).isEqualTo(compositionId.toString());
        assertThat(response.title()).isEqualTo("Ma composition");
        assertThat(response.format()).isEqualTo("9:16");
        assertThat(response.exportStatus()).isEqualTo("idle");
        verify(compositionRepository).save(any(Composition.class));
    }

    @Test
    @DisplayName("createComposition — analyse introuvable → BusinessException")
    void createComposition_analysisNotFound_throwsBusinessException() {
        when(videoAnalysisRepository.findByIdAndUser_Id(analysisId, userId))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> compositionService.createComposition(
                userId,
                new CreateCompositionRequest(analysisId.toString(), null, null)
        ))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("Analyse introuvable");

        verify(compositionRepository, never()).save(any());
    }

    @Test
    @DisplayName("createComposition — titre null → titre par défaut utilisé")
    void createComposition_nullTitle_usesDefault() {
        when(videoAnalysisRepository.findByIdAndUser_Id(analysisId, userId))
                .thenReturn(Optional.of(analysis));

        Composition saved = new Composition();
        saved.setId(compositionId);
        saved.setUserId(userId);
        saved.setAnalysisId(analysisId);
        saved.setTitle("Ma composition");
        saved.setFormat("9:16");
        saved.setCompositionJson("{}");
        saved.setDurationSeconds(0.0);
        saved.setExportStatus("idle");
        saved.setCreditsUsed(0);
        saved.setCreatedAt(LocalDateTime.now());
        saved.setUpdatedAt(LocalDateTime.now());

        when(compositionRepository.save(any(Composition.class))).thenReturn(saved);

        CompositionResponse response = compositionService.createComposition(
                userId,
                new CreateCompositionRequest(analysisId.toString(), null, null)
        );

        assertThat(response.title()).isEqualTo("Ma composition");
        assertThat(response.format()).isEqualTo("9:16");
    }

    @Test
    @DisplayName("saveComposition — composition existante → sauvegardée et retournée")
    void saveComposition_found_updatesAndReturns() throws Exception {
        Map<String, Object> jsonData = Map.of("layers", List.of(), "version", 1);
        String jsonString = objectMapper.writeValueAsString(jsonData);

        when(compositionRepository.findByIdAndUserIdAndDeletedAtIsNull(compositionId, userId))
                .thenReturn(Optional.of(composition));
        when(compositionRepository.save(any(Composition.class))).thenAnswer(inv -> inv.getArgument(0));

        CompositionResponse response = compositionService.saveComposition(
                compositionId,
                userId,
                new SaveCompositionRequest("Nouveau titre", jsonData, "16:9", 12.5)
        );

        assertThat(response.title()).isEqualTo("Nouveau titre");
        assertThat(response.format()).isEqualTo("16:9");
        assertThat(response.durationSeconds()).isEqualTo(12.5);
        assertThat(response.compositionJson()).isNotNull();
    }

    @Test
    @DisplayName("saveComposition — composition introuvable → BusinessException")
    void saveComposition_notFound_throwsBusinessException() {
        when(compositionRepository.findByIdAndUserIdAndDeletedAtIsNull(compositionId, userId))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> compositionService.saveComposition(
                compositionId,
                userId,
                new SaveCompositionRequest("T", Map.of(), "9:16", 0.0)
        ))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("Composition introuvable");
    }

    @Test
    @DisplayName("getComposition — composition existante → retournée")
    void getComposition_found_returnsResponse() {
        when(compositionRepository.findByIdAndUserIdAndDeletedAtIsNull(compositionId, userId))
                .thenReturn(Optional.of(composition));

        CompositionResponse response = compositionService.getComposition(compositionId, userId);

        assertThat(response.id()).isEqualTo(compositionId.toString());
        assertThat(response.userId()).isEqualTo(userId.toString());
    }

    @Test
    @DisplayName("getComposition — composition introuvable → BusinessException")
    void getComposition_notFound_throwsBusinessException() {
        when(compositionRepository.findByIdAndUserIdAndDeletedAtIsNull(compositionId, userId))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> compositionService.getComposition(compositionId, userId))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("Composition introuvable");
    }

    @Test
    @DisplayName("listCompositions — retourne toutes les compositions de l'utilisateur")
    void listCompositions_returnsUserCompositions() {
        when(compositionRepository.findByUserIdAndDeletedAtIsNull(userId))
                .thenReturn(List.of(composition));

        List<CompositionResponse> result = compositionService.listCompositions(userId);

        assertThat(result).hasSize(1);
        assertThat(result.get(0).userId()).isEqualTo(userId.toString());
    }

    @Test
    @DisplayName("listCompositions — aucune composition → liste vide")
    void listCompositions_noCompositions_returnsEmptyList() {
        when(compositionRepository.findByUserIdAndDeletedAtIsNull(userId))
                .thenReturn(List.of());

        List<CompositionResponse> result = compositionService.listCompositions(userId);

        assertThat(result).isEmpty();
    }
}
