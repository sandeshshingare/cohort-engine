package com.cred.cohort.admin.controller;

import com.cred.cohort.admin.service.CohortService;
import com.cred.cohort.common.dto.CohortResponse;
import com.cred.cohort.common.model.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(CohortController.class)
@DisplayName("Cohort Controller API Tests")
class CohortControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockBean
    private CohortService cohortService;

    private CohortDefinition validCohortDefinition;
    private CohortResponse cohortResponse;
    private UUID cohortId;

    @BeforeEach
    void setUp() {
        cohortId = UUID.randomUUID();

        Window window = Window.builder()
                .type(WindowType.TUMBLING)
                .size(5)
                .unit(TimeUnit.MINUTES)
                .build();

        Condition condition = Condition.builder()
                .fn(AggregateFunc.COUNT)
                .op(CompareOp.GTE)
                .value(3.0)
                .build();

        EventGroup group = EventGroup.builder()
                .event("bill_payment")
                .having(List.of(condition))
                .build();

        Rule rule = Rule.builder()
                .window(window)
                .groups(List.of(group))
                .build();

        validCohortDefinition = CohortDefinition.builder()
                .name("power-payers")
                .description("High value frequent payers")
                .rule(rule)
                .ttlSeconds(600)
                .build();

        cohortResponse = CohortResponse.builder()
                .id(cohortId)
                .name("power-payers")
                .description("High value frequent payers")
                .status(CohortStatus.DEPLOYING)
                .ttlSeconds(600)
                .build();
    }

    @Test
    @DisplayName("POST /api/v1/cohorts - Should create cohort successfully")
    void testCreateCohort_Success() throws Exception {
        when(cohortService.createCohort(any(CohortDefinition.class), eq("test-user")))
                .thenReturn(cohortResponse);

        mockMvc.perform(post("/api/v1/cohorts")
                        .header("X-User-Id", "test-user")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(validCohortDefinition)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(cohortId.toString()))
                .andExpect(jsonPath("$.name").value("power-payers"))
                .andExpect(jsonPath("$.status").value("DEPLOYING"));

        verify(cohortService).createCohort(any(CohortDefinition.class), eq("test-user"));
    }

    @Test
    @DisplayName("POST /api/v1/cohorts - Should use default user-id when header missing")
    void testCreateCohort_DefaultUserId() throws Exception {
        when(cohortService.createCohort(any(CohortDefinition.class), eq("system")))
                .thenReturn(cohortResponse);

        mockMvc.perform(post("/api/v1/cohorts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(validCohortDefinition)))
                .andExpect(status().isCreated());

        verify(cohortService).createCohort(any(CohortDefinition.class), eq("system"));
    }

    @Test
    @DisplayName("POST /api/v1/cohorts - Should reject invalid name format")
    void testCreateCohort_InvalidNameFormat() throws Exception {
        CohortDefinition invalid = CohortDefinition.builder()
                .name("Invalid_Name_123") // Contains uppercase and underscore
                .description(validCohortDefinition.getDescription())
                .rule(validCohortDefinition.getRule())
                .ttlSeconds(validCohortDefinition.getTtlSeconds())
                .build();

        mockMvc.perform(post("/api/v1/cohorts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(invalid)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("VALIDATION_FAILED"));

        verify(cohortService, never()).createCohort(any(), any());
    }

    @Test
    @DisplayName("POST /api/v1/cohorts - Should reject empty name")
    void testCreateCohort_EmptyName() throws Exception {
        CohortDefinition invalid = CohortDefinition.builder()
                .name("")
                .description(validCohortDefinition.getDescription())
                .rule(validCohortDefinition.getRule())
                .ttlSeconds(validCohortDefinition.getTtlSeconds())
                .build();

        mockMvc.perform(post("/api/v1/cohorts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(invalid)))
                .andExpect(status().isBadRequest());

        verify(cohortService, never()).createCohort(any(), any());
    }

    @Test
    @DisplayName("POST /api/v1/cohorts - Should reject null name")
    void testCreateCohort_NullName() throws Exception {
        CohortDefinition invalid = CohortDefinition.builder()
                .name(null)
                .description(validCohortDefinition.getDescription())
                .rule(validCohortDefinition.getRule())
                .ttlSeconds(validCohortDefinition.getTtlSeconds())
                .build();

        mockMvc.perform(post("/api/v1/cohorts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(invalid)))
                .andExpect(status().isBadRequest());

        verify(cohortService, never()).createCohort(any(), any());
    }

    @Test
    @DisplayName("POST /api/v1/cohorts - Should reject name starting with hyphen")
    void testCreateCohort_NameStartsWithHyphen() throws Exception {
        CohortDefinition invalid = CohortDefinition.builder()
                .name("-invalid-name")
                .description(validCohortDefinition.getDescription())
                .rule(validCohortDefinition.getRule())
                .ttlSeconds(validCohortDefinition.getTtlSeconds())
                .build();

        mockMvc.perform(post("/api/v1/cohorts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(invalid)))
                .andExpect(status().isBadRequest());

        verify(cohortService, never()).createCohort(any(), any());
    }

    @Test
    @DisplayName("POST /api/v1/cohorts - Should reject name ending with hyphen")
    void testCreateCohort_NameEndsWithHyphen() throws Exception {
        CohortDefinition invalid = CohortDefinition.builder()
                .name("invalid-name-")
                .description(validCohortDefinition.getDescription())
                .rule(validCohortDefinition.getRule())
                .ttlSeconds(validCohortDefinition.getTtlSeconds())
                .build();

        mockMvc.perform(post("/api/v1/cohorts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(invalid)))
                .andExpect(status().isBadRequest());

        verify(cohortService, never()).createCohort(any(), any());
    }

    @Test
    @DisplayName("POST /api/v1/cohorts - Should reject name exceeding 64 characters")
    void testCreateCohort_NameTooLong() throws Exception {
        String longName = "a".repeat(65);
        CohortDefinition invalid = CohortDefinition.builder()
                .name(longName)
                .description(validCohortDefinition.getDescription())
                .rule(validCohortDefinition.getRule())
                .ttlSeconds(validCohortDefinition.getTtlSeconds())
                .build();

        mockMvc.perform(post("/api/v1/cohorts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(invalid)))
                .andExpect(status().isBadRequest());

        verify(cohortService, never()).createCohort(any(), any());
    }

    @Test
    @DisplayName("POST /api/v1/cohorts - Should accept valid name at boundary (64 chars)")
    void testCreateCohort_NameAtBoundary() throws Exception {
        String boundaryName = "a".repeat(64);
        CohortDefinition valid = CohortDefinition.builder()
                .name(boundaryName)
                .description(validCohortDefinition.getDescription())
                .rule(validCohortDefinition.getRule())
                .ttlSeconds(validCohortDefinition.getTtlSeconds())
                .build();

        when(cohortService.createCohort(any(), any())).thenReturn(cohortResponse);

        mockMvc.perform(post("/api/v1/cohorts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(valid)))
                .andExpect(status().isCreated());

        verify(cohortService).createCohort(any(), any());
    }

    @Test
    @DisplayName("POST /api/v1/cohorts - Should reject null rule")
    void testCreateCohort_NullRule() throws Exception {
        CohortDefinition invalid = CohortDefinition.builder()
                .name(validCohortDefinition.getName())
                .description(validCohortDefinition.getDescription())
                .rule(null)
                .ttlSeconds(validCohortDefinition.getTtlSeconds())
                .build();

        mockMvc.perform(post("/api/v1/cohorts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(invalid)))
                .andExpect(status().isBadRequest());

        verify(cohortService, never()).createCohort(any(), any());
    }

    @Test
    @DisplayName("POST /api/v1/cohorts - Should reject TTL below minimum (60 seconds)")
    void testCreateCohort_TTLBelowMinimum() throws Exception {
        CohortDefinition invalid = CohortDefinition.builder()
                .name(validCohortDefinition.getName())
                .description(validCohortDefinition.getDescription())
                .rule(validCohortDefinition.getRule())
                .ttlSeconds(59)
                .build();

        mockMvc.perform(post("/api/v1/cohorts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(invalid)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("VALIDATION_FAILED"));

        verify(cohortService, never()).createCohort(any(), any());
    }

    @Test
    @DisplayName("POST /api/v1/cohorts - Should reject TTL above maximum (2592000 seconds)")
    void testCreateCohort_TTLAboveMaximum() throws Exception {
        CohortDefinition invalid = CohortDefinition.builder()
                .name(validCohortDefinition.getName())
                .description(validCohortDefinition.getDescription())
                .rule(validCohortDefinition.getRule())
                .ttlSeconds(2592001)
                .build();

        mockMvc.perform(post("/api/v1/cohorts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(invalid)))
                .andExpect(status().isBadRequest());

        verify(cohortService, never()).createCohort(any(), any());
    }

    @Test
    @DisplayName("POST /api/v1/cohorts - Should accept null TTL (permanent membership)")
    void testCreateCohort_NullTTL() throws Exception {
        CohortDefinition valid = CohortDefinition.builder()
                .name(validCohortDefinition.getName())
                .description(validCohortDefinition.getDescription())
                .rule(validCohortDefinition.getRule())
                .ttlSeconds(null)
                .build();

        CohortResponse responseWithoutTTL = CohortResponse.builder()
                .id(cohortResponse.getId())
                .name(cohortResponse.getName())
                .description(cohortResponse.getDescription())
                .rule(cohortResponse.getRule())
                .status(cohortResponse.getStatus())
                .createdAt(cohortResponse.getCreatedAt())
                .createdBy(cohortResponse.getCreatedBy())
                .ttlSeconds(null)
                .build();

        when(cohortService.createCohort(any(), any())).thenReturn(responseWithoutTTL);

        mockMvc.perform(post("/api/v1/cohorts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(valid)))
                .andExpect(status().isCreated());

        verify(cohortService).createCohort(any(), any());
    }

    @Test
    @DisplayName("POST /api/v1/cohorts - Should accept TTL at minimum boundary (60 seconds)")
    void testCreateCohort_TTLAtMinimum() throws Exception {
        CohortDefinition valid = CohortDefinition.builder()
                .name(validCohortDefinition.getName())
                .description(validCohortDefinition.getDescription())
                .rule(validCohortDefinition.getRule())
                .ttlSeconds(60)
                .build();

        when(cohortService.createCohort(any(), any())).thenReturn(cohortResponse);

        mockMvc.perform(post("/api/v1/cohorts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(valid)))
                .andExpect(status().isCreated());

        verify(cohortService).createCohort(any(), any());
    }

    @Test
    @DisplayName("POST /api/v1/cohorts - Should accept TTL at maximum boundary (2592000 seconds)")
    void testCreateCohort_TTLAtMaximum() throws Exception {
        CohortDefinition valid = CohortDefinition.builder()
                .name(validCohortDefinition.getName())
                .description(validCohortDefinition.getDescription())
                .rule(validCohortDefinition.getRule())
                .ttlSeconds(2592000)
                .build();

        when(cohortService.createCohort(any(), any())).thenReturn(cohortResponse);

        mockMvc.perform(post("/api/v1/cohorts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(valid)))
                .andExpect(status().isCreated());

        verify(cohortService).createCohort(any(), any());
    }

    @Test
    @DisplayName("GET /api/v1/cohorts/{id} - Should retrieve cohort successfully")
    void testGetCohort_Success() throws Exception {
        when(cohortService.getCohort(cohortId)).thenReturn(cohortResponse);

        mockMvc.perform(get("/api/v1/cohorts/{id}", cohortId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(cohortId.toString()))
                .andExpect(jsonPath("$.name").value("power-payers"));

        verify(cohortService).getCohort(cohortId);
    }

    @Test
    @DisplayName("GET /api/v1/cohorts/{id} - Should return 404 for non-existent cohort")
    void testGetCohort_NotFound() throws Exception {
        UUID nonExistentId = UUID.randomUUID();
        when(cohortService.getCohort(nonExistentId))
                .thenThrow(new com.cred.cohort.common.exception.CohortNotFoundException(nonExistentId));

        mockMvc.perform(get("/api/v1/cohorts/{id}", nonExistentId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").exists());

        verify(cohortService).getCohort(nonExistentId);
    }

    @Test
    @DisplayName("GET /api/v1/cohorts/{id} - Should reject invalid UUID format")
    void testGetCohort_InvalidUUID() throws Exception {
        mockMvc.perform(get("/api/v1/cohorts/{id}", "invalid-uuid"))
                .andExpect(status().isBadRequest());

        verify(cohortService, never()).getCohort(any());
    }

    @Test
    @DisplayName("GET /api/v1/cohorts - Should list all cohorts")
    void testListCohorts_Success() throws Exception {
        CohortResponse anotherResponse = CohortResponse.builder()
                .id(UUID.randomUUID())
                .name("another-cohort")
                .description(cohortResponse.getDescription())
                .rule(cohortResponse.getRule())
                .status(cohortResponse.getStatus())
                .ttlSeconds(cohortResponse.getTtlSeconds())
                .createdAt(cohortResponse.getCreatedAt())
                .createdBy(cohortResponse.getCreatedBy())
                .build();

        List<CohortResponse> cohorts = Arrays.asList(cohortResponse, anotherResponse);

        when(cohortService.listCohorts()).thenReturn(cohorts);

        mockMvc.perform(get("/api/v1/cohorts"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));

        verify(cohortService).listCohorts();
    }

    @Test
    @DisplayName("GET /api/v1/cohorts - Should return empty list when no cohorts exist")
    void testListCohorts_Empty() throws Exception {
        when(cohortService.listCohorts()).thenReturn(List.of());

        mockMvc.perform(get("/api/v1/cohorts"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));

        verify(cohortService).listCohorts();
    }

    @Test
    @DisplayName("POST /api/v1/cohorts/{id}/pause - Should pause cohort successfully")
    void testPauseCohort_Success() throws Exception {
        doNothing().when(cohortService).pauseCohort(cohortId);

        mockMvc.perform(post("/api/v1/cohorts/{id}/pause", cohortId))
                .andExpect(status().isAccepted());

        verify(cohortService).pauseCohort(cohortId);
    }

    @Test
    @DisplayName("POST /api/v1/cohorts/{id}/pause - Should return 404 for non-existent cohort")
    void testPauseCohort_NotFound() throws Exception {
        UUID nonExistentId = UUID.randomUUID();
        doThrow(new com.cred.cohort.common.exception.CohortNotFoundException(nonExistentId))
                .when(cohortService).pauseCohort(nonExistentId);

        mockMvc.perform(post("/api/v1/cohorts/{id}/pause", nonExistentId))
                .andExpect(status().isNotFound());

        verify(cohortService).pauseCohort(nonExistentId);
    }

    @Test
    @DisplayName("POST /api/v1/cohorts/{id}/resume - Should resume cohort successfully")
    void testResumeCohort_Success() throws Exception {
        doNothing().when(cohortService).resumeCohort(cohortId);

        mockMvc.perform(post("/api/v1/cohorts/{id}/resume", cohortId))
                .andExpect(status().isAccepted());

        verify(cohortService).resumeCohort(cohortId);
    }

    @Test
    @DisplayName("POST /api/v1/cohorts/{id}/resume - Should return 404 for non-existent cohort")
    void testResumeCohort_NotFound() throws Exception {
        UUID nonExistentId = UUID.randomUUID();
        doThrow(new com.cred.cohort.common.exception.CohortNotFoundException(nonExistentId))
                .when(cohortService).resumeCohort(nonExistentId);

        mockMvc.perform(post("/api/v1/cohorts/{id}/resume", nonExistentId))
                .andExpect(status().isNotFound());

        verify(cohortService).resumeCohort(nonExistentId);
    }

    @Test
    @DisplayName("DELETE /api/v1/cohorts/{id} - Should delete cohort successfully")
    void testDeleteCohort_Success() throws Exception {
        doNothing().when(cohortService).deleteCohort(cohortId);

        mockMvc.perform(delete("/api/v1/cohorts/{id}", cohortId))
                .andExpect(status().isAccepted());

        verify(cohortService).deleteCohort(cohortId);
    }

    @Test
    @DisplayName("DELETE /api/v1/cohorts/{id} - Should return 404 for non-existent cohort")
    void testDeleteCohort_NotFound() throws Exception {
        UUID nonExistentId = UUID.randomUUID();
        doThrow(new com.cred.cohort.common.exception.CohortNotFoundException(nonExistentId))
                .when(cohortService).deleteCohort(nonExistentId);

        mockMvc.perform(delete("/api/v1/cohorts/{id}", nonExistentId))
                .andExpect(status().isNotFound());

        verify(cohortService).deleteCohort(nonExistentId);
    }

    @Test
    @DisplayName("POST /api/v1/cohorts - Should reject invalid JSON")
    void testCreateCohort_InvalidJSON() throws Exception {
        mockMvc.perform(post("/api/v1/cohorts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{ invalid json }"))
                .andExpect(status().isBadRequest());

        verify(cohortService, never()).createCohort(any(), any());
    }

    @Test
    @DisplayName("POST /api/v1/cohorts - Should reject missing Content-Type header")
    void testCreateCohort_MissingContentType() throws Exception {
        mockMvc.perform(post("/api/v1/cohorts")
                        .content(objectMapper.writeValueAsString(validCohortDefinition)))
                .andExpect(status().isUnsupportedMediaType());

        verify(cohortService, never()).createCohort(any(), any());
    }
}

