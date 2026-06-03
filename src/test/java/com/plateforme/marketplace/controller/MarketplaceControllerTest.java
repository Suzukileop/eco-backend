package com.plateforme.marketplace.controller;

import com.plateforme.marketplace.dto.CreatorProfileResponse;
import com.plateforme.marketplace.service.ContentPostService;
import com.plateforme.marketplace.service.MarketplaceService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class MarketplaceControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private MarketplaceService marketplaceService;

    @MockBean
    private ContentPostService contentPostService;

    @Test
    @DisplayName("GET /creators sans JWT → 200")
    void getCreators_noAuth_200() throws Exception {
        UUID uid = UUID.randomUUID();
        CreatorProfileResponse row = new CreatorProfileResponse(
                uid, "Name", null, null, "bio", "niche", null, List.of(), false, 0L, null, List.of());

        when(marketplaceService.getCreators(isNull(), isNull(), eq(false), any()))
                .thenReturn(new PageImpl<>(List.of(row), PageRequest.of(0, 20), 1));

        mockMvc.perform(get("/api/marketplace/creators").accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].userId").value(uid.toString()));
    }

    @Test
    @DisplayName("GET /contents avec genre → délègue au service")
    void getPublicContents_filterByGenre() throws Exception {
        when(contentPostService.getPublicPosts(eq("Tech"), isNull(), any()))
                .thenReturn(new PageImpl<>(List.of(), PageRequest.of(0, 20), 0));

        mockMvc.perform(get("/api/marketplace/contents").param("genre", "Tech"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));
    }
}
