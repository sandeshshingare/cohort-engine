package com.cred.cohort.admin.service;

import com.cred.cohort.admin.entity.CohortEntity;
import com.cred.cohort.admin.entity.JobDeploymentEntity;
import com.cred.cohort.admin.mapper.CohortMapper;
import com.cred.cohort.admin.repository.CohortRepository;
import com.cred.cohort.admin.repository.JobDeploymentRepository;
import com.cred.cohort.common.dto.CohortResponse;
import com.cred.cohort.common.exception.CohortNotFoundException;
import com.cred.cohort.common.exception.ValidationException;
import com.cred.cohort.common.model.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.mockito.Mockito.lenient;

@ExtendWith(MockitoExtension.class)
@DisplayName("Cohort Service Tests")
class CohortServiceTest {

    @Mock
    private CohortRepository cohortRepository;

    @Mock
    private JobDeploymentRepository jobDeploymentRepository;

    @Mock
    private RuleValidationService ruleValidationService;

    @Mock
    private JobOrchestratorClient jobOrchestratorClient;

    @Mock
    private CohortDeletionPublisher cohortDeletionPublisher;

    @Mock
    private CohortMapper cohortMapper;

    @Spy
    private ObjectMapper objectMapper = new ObjectMapper();

    @InjectMocks
    private CohortService cohortService;

    private CohortDefinition validCohortDefinition;
    private CohortEntity cohortEntity;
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

        cohortEntity = CohortEntity.builder()
                .id(cohortId)
                .name("power-payers")
                .description("High value frequent payers")
                .rule("{\"window\":{\"type\":\"TUMBLING\",\"size\":5,\"unit\":\"MINUTES\"},\"groups\":[{\"event\":\"bill_payment\",\"having\":[{\"fn\":\"COUNT\",\"op\":\"GTE\",\"value\":3.0}]}]}")
                .ttlSeconds(600)
                .status(CohortStatus.DEPLOYING)
                .createdBy("test-user")
                .createdAt(Instant.now())
                .build();
    }

    @Test
    @DisplayName("createCohort - Should throw ValidationException for duplicate name")
    void testCreateCohort_DuplicateName() {
        when(cohortRepository.existsByName("power-payers")).thenReturn(true);

        assertThatThrownBy(() -> cohortService.createCohort(validCohortDefinition, "test-user"))
                .isInstanceOf(ValidationException.class)
                .hasMessageContaining("already exists");

        verify(cohortRepository).existsByName("power-payers");
        verify(ruleValidationService, never()).validate(any());
        verify(cohortRepository, never()).save(any());
    }

    @Test
    @DisplayName("createCohort - Should throw ValidationException when rule validation fails")
    void testCreateCohort_RuleValidationFails() {
        when(cohortRepository.existsByName("power-payers")).thenReturn(false);
        doThrow(new ValidationException("rule", "INVALID_RULE", "Invalid rule"))
                .when(ruleValidationService).validate(any(Rule.class));

        assertThatThrownBy(() -> cohortService.createCohort(validCohortDefinition, "test-user"))
                .isInstanceOf(ValidationException.class);

        verify(cohortRepository).existsByName("power-payers");
        verify(ruleValidationService).validate(any(Rule.class));
        verify(cohortRepository, never()).save(any());
    }

    @Test
    @DisplayName("getCohort - Should retrieve cohort successfully")
    void testGetCohort_Success() {
        CohortResponse expectedResponse = CohortResponse.builder()
                .id(cohortId)
                .name(cohortEntity.getName())
                .description(cohortEntity.getDescription())
                .ttlSeconds(cohortEntity.getTtlSeconds())
                .status(cohortEntity.getStatus())
                .createdAt(cohortEntity.getCreatedAt())
                .createdBy(cohortEntity.getCreatedBy())
                .build();

        when(cohortRepository.findById(cohortId)).thenReturn(Optional.of(cohortEntity));
        when(jobOrchestratorClient.getJobStatus(cohortId)).thenReturn(null);
        when(cohortMapper.toResponse(cohortEntity)).thenReturn(expectedResponse);

        CohortResponse response = cohortService.getCohort(cohortId);

        assertThat(response).isNotNull();
        assertThat(response.getId()).isEqualTo(cohortId);
        verify(cohortRepository).findById(cohortId);
    }

    @Test
    @DisplayName("getCohort - Should throw CohortNotFoundException for non-existent cohort")
    void testGetCohort_NotFound() {
        UUID nonExistentId = UUID.randomUUID();
        when(cohortRepository.findById(nonExistentId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> cohortService.getCohort(nonExistentId))
                .isInstanceOf(CohortNotFoundException.class);

        verify(cohortRepository).findById(nonExistentId);
    }

    @Test
    @DisplayName("getCohortByName - Should retrieve cohort by name successfully")
    void testGetCohortByName_Success() {
        CohortResponse expectedResponse = CohortResponse.builder()
                .id(cohortId)
                .name("power-payers")
                .description(cohortEntity.getDescription())
                .ttlSeconds(cohortEntity.getTtlSeconds())
                .status(cohortEntity.getStatus())
                .createdAt(cohortEntity.getCreatedAt())
                .createdBy(cohortEntity.getCreatedBy())
                .build();

        when(cohortRepository.findByName("power-payers")).thenReturn(Optional.of(cohortEntity));
        when(cohortMapper.toResponse(cohortEntity)).thenReturn(expectedResponse);

        CohortResponse response = cohortService.getCohortByName("power-payers");

        assertThat(response).isNotNull();
        assertThat(response.getName()).isEqualTo("power-payers");
        verify(cohortRepository).findByName("power-payers");
    }

    @Test
    @DisplayName("getCohortByName - Should throw CohortNotFoundException for non-existent name")
    void testGetCohortByName_NotFound() {
        when(cohortRepository.findByName("non-existent")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> cohortService.getCohortByName("non-existent"))
                .isInstanceOf(CohortNotFoundException.class);

        verify(cohortRepository).findByName("non-existent");
    }

    @Test
    @DisplayName("listCohorts - Should return all non-deleted cohorts")
    void testListCohorts_Success() {
        CohortEntity deletedCohort = CohortEntity.builder()
                .id(UUID.randomUUID())
                .name("deleted-cohort")
                .description(cohortEntity.getDescription())
                .rule(cohortEntity.getRule())
                .ttlSeconds(cohortEntity.getTtlSeconds())
                .status(CohortStatus.DELETED)
                .createdBy(cohortEntity.getCreatedBy())
                .createdAt(cohortEntity.getCreatedAt())
                .build();

        CohortResponse activeResponse = CohortResponse.builder()
                .id(cohortId)
                .name("power-payers")
                .description(cohortEntity.getDescription())
                .ttlSeconds(cohortEntity.getTtlSeconds())
                .status(cohortEntity.getStatus())
                .createdAt(cohortEntity.getCreatedAt())
                .createdBy(cohortEntity.getCreatedBy())
                .build();

        when(cohortRepository.findAll()).thenReturn(List.of(cohortEntity, deletedCohort));
        when(cohortMapper.toResponse(cohortEntity)).thenReturn(activeResponse);

        List<CohortResponse> responses = cohortService.listCohorts();

        assertThat(responses).hasSize(1);
        assertThat(responses.get(0).getName()).isEqualTo("power-payers");
        verify(cohortRepository).findAll();
    }

    @Test
    @DisplayName("listCohortsByStatus - Should return cohorts filtered by status")
    void testListCohortsByStatus_Success() {
        CohortEntity runningEntity = CohortEntity.builder()
                .id(cohortEntity.getId())
                .name(cohortEntity.getName())
                .description(cohortEntity.getDescription())
                .rule(cohortEntity.getRule())
                .ttlSeconds(cohortEntity.getTtlSeconds())
                .status(CohortStatus.RUNNING)
                .createdBy(cohortEntity.getCreatedBy())
                .createdAt(cohortEntity.getCreatedAt())
                .build();

        CohortResponse runningResponse = CohortResponse.builder()
                .id(cohortId)
                .name(cohortEntity.getName())
                .description(cohortEntity.getDescription())
                .ttlSeconds(cohortEntity.getTtlSeconds())
                .status(CohortStatus.RUNNING)
                .createdAt(cohortEntity.getCreatedAt())
                .createdBy(cohortEntity.getCreatedBy())
                .build();

        when(cohortRepository.findByStatus(CohortStatus.RUNNING))
                .thenReturn(List.of(runningEntity));
        when(cohortMapper.toResponse(runningEntity)).thenReturn(runningResponse);

        List<CohortResponse> responses = cohortService.listCohortsByStatus(CohortStatus.RUNNING);

        assertThat(responses).hasSize(1);
        assertThat(responses.get(0).getStatus()).isEqualTo(CohortStatus.RUNNING);
        verify(cohortRepository).findByStatus(CohortStatus.RUNNING);
    }

    @Test
    @DisplayName("pauseCohort - Should pause running cohort successfully")
    void testPauseCohort_Success() {
        CohortEntity runningEntity = CohortEntity.builder()
                .id(cohortEntity.getId())
                .name(cohortEntity.getName())
                .description(cohortEntity.getDescription())
                .rule(cohortEntity.getRule())
                .ttlSeconds(cohortEntity.getTtlSeconds())
                .status(CohortStatus.RUNNING)
                .createdBy(cohortEntity.getCreatedBy())
                .createdAt(cohortEntity.getCreatedAt())
                .build();

        when(cohortRepository.findById(cohortId)).thenReturn(Optional.of(runningEntity));
        doNothing().when(jobOrchestratorClient).pauseJob(cohortId);
        when(cohortRepository.save(any(CohortEntity.class))).thenReturn(runningEntity);

        cohortService.pauseCohort(cohortId);

        verify(cohortRepository).findById(cohortId);
        verify(jobOrchestratorClient).pauseJob(cohortId);
        verify(cohortRepository).save(argThat(entity -> entity.getStatus() == CohortStatus.PAUSED));
    }

    @Test
    @DisplayName("pauseCohort - Should throw ValidationException when cohort is not running")
    void testPauseCohort_InvalidState() {
        CohortEntity pausedEntity = CohortEntity.builder()
                .id(cohortEntity.getId())
                .name(cohortEntity.getName())
                .description(cohortEntity.getDescription())
                .rule(cohortEntity.getRule())
                .ttlSeconds(cohortEntity.getTtlSeconds())
                .status(CohortStatus.PAUSED)
                .createdBy(cohortEntity.getCreatedBy())
                .createdAt(cohortEntity.getCreatedAt())
                .build();

        when(cohortRepository.findById(cohortId)).thenReturn(Optional.of(pausedEntity));

        assertThatThrownBy(() -> cohortService.pauseCohort(cohortId))
                .isInstanceOf(ValidationException.class)
                .hasMessageContaining("Can only pause running cohorts");

        verify(cohortRepository).findById(cohortId);
        verify(jobOrchestratorClient, never()).pauseJob(any());
        verify(cohortRepository, never()).save(any());
    }

    @Test
    @DisplayName("pauseCohort - Should throw CohortNotFoundException for non-existent cohort")
    void testPauseCohort_NotFound() {
        UUID nonExistentId = UUID.randomUUID();
        when(cohortRepository.findById(nonExistentId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> cohortService.pauseCohort(nonExistentId))
                .isInstanceOf(CohortNotFoundException.class);

        verify(cohortRepository).findById(nonExistentId);
    }

    @Test
    @DisplayName("resumeCohort - Should resume paused cohort successfully")
    void testResumeCohort_Success() {
        CohortEntity pausedEntity = CohortEntity.builder()
                .id(cohortEntity.getId())
                .name(cohortEntity.getName())
                .description(cohortEntity.getDescription())
                .rule(cohortEntity.getRule())
                .ttlSeconds(cohortEntity.getTtlSeconds())
                .status(CohortStatus.PAUSED)
                .createdBy(cohortEntity.getCreatedBy())
                .createdAt(cohortEntity.getCreatedAt())
                .build();

        JobDeploymentEntity deployment = JobDeploymentEntity.builder()
                .cohortId(cohortId)
                .savepointPath("/savepoints/cohort-123")
                .build();

        when(cohortRepository.findById(cohortId)).thenReturn(Optional.of(pausedEntity));
        when(jobDeploymentRepository.findTopByCohortIdOrderByCreatedAtDesc(cohortId))
                .thenReturn(Optional.of(deployment));
        doNothing().when(jobOrchestratorClient).resumeJob(eq(cohortId), anyString());
        when(cohortRepository.save(any(CohortEntity.class))).thenReturn(pausedEntity);

        cohortService.resumeCohort(cohortId);

        verify(cohortRepository).findById(cohortId);
        verify(jobDeploymentRepository).findTopByCohortIdOrderByCreatedAtDesc(cohortId);
        verify(jobOrchestratorClient).resumeJob(cohortId, "/savepoints/cohort-123");
        verify(cohortRepository).save(argThat(entity -> entity.getStatus() == CohortStatus.RUNNING));
    }

    @Test
    @DisplayName("resumeCohort - Should resume without savepoint if none exists")
    void testResumeCohort_NoSavepoint() {
        CohortEntity pausedEntity = CohortEntity.builder()
                .id(cohortEntity.getId())
                .name(cohortEntity.getName())
                .description(cohortEntity.getDescription())
                .rule(cohortEntity.getRule())
                .ttlSeconds(cohortEntity.getTtlSeconds())
                .status(CohortStatus.PAUSED)
                .createdBy(cohortEntity.getCreatedBy())
                .createdAt(cohortEntity.getCreatedAt())
                .build();

        when(cohortRepository.findById(cohortId)).thenReturn(Optional.of(pausedEntity));
        when(jobDeploymentRepository.findTopByCohortIdOrderByCreatedAtDesc(cohortId))
                .thenReturn(Optional.empty());
        doNothing().when(jobOrchestratorClient).resumeJob(eq(cohortId), isNull());
        when(cohortRepository.save(any(CohortEntity.class))).thenReturn(pausedEntity);

        cohortService.resumeCohort(cohortId);

        verify(jobOrchestratorClient).resumeJob(cohortId, null);
    }

    @Test
    @DisplayName("resumeCohort - Should throw ValidationException when cohort is not paused")
    void testResumeCohort_InvalidState() {
        CohortEntity runningEntity = CohortEntity.builder()
                .id(cohortEntity.getId())
                .name(cohortEntity.getName())
                .description(cohortEntity.getDescription())
                .rule(cohortEntity.getRule())
                .ttlSeconds(cohortEntity.getTtlSeconds())
                .status(CohortStatus.RUNNING)
                .createdBy(cohortEntity.getCreatedBy())
                .createdAt(cohortEntity.getCreatedAt())
                .build();

        when(cohortRepository.findById(cohortId)).thenReturn(Optional.of(runningEntity));

        assertThatThrownBy(() -> cohortService.resumeCohort(cohortId))
                .isInstanceOf(ValidationException.class)
                .hasMessageContaining("Can only resume paused cohorts");

        verify(cohortRepository).findById(cohortId);
        verify(jobOrchestratorClient, never()).resumeJob(any(), any());
    }

    @Test
    @DisplayName("resumeCohort - Should throw CohortNotFoundException for non-existent cohort")
    void testResumeCohort_NotFound() {
        UUID nonExistentId = UUID.randomUUID();
        when(cohortRepository.findById(nonExistentId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> cohortService.resumeCohort(nonExistentId))
                .isInstanceOf(CohortNotFoundException.class);

        verify(cohortRepository).findById(nonExistentId);
    }

    @Test
    @DisplayName("deleteCohort - Should delete cohort successfully")
    void testDeleteCohort_Success() {
        when(cohortRepository.findById(cohortId)).thenReturn(Optional.of(cohortEntity));
        doNothing().when(jobOrchestratorClient).deleteJob(cohortId);
        doNothing().when(cohortDeletionPublisher).publishDeletion(anyString());
        when(cohortRepository.save(any(CohortEntity.class))).thenReturn(cohortEntity);

        cohortService.deleteCohort(cohortId);

        verify(cohortRepository).findById(cohortId);
        verify(jobOrchestratorClient).deleteJob(cohortId);
        verify(cohortRepository).save(argThat(entity -> entity.getStatus() == CohortStatus.DELETED));
        verify(cohortDeletionPublisher).publishDeletion(cohortId.toString());
    }

    @Test
    @DisplayName("deleteCohort - Should throw CohortNotFoundException for non-existent cohort")
    void testDeleteCohort_NotFound() {
        UUID nonExistentId = UUID.randomUUID();
        when(cohortRepository.findById(nonExistentId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> cohortService.deleteCohort(nonExistentId))
                .isInstanceOf(CohortNotFoundException.class);

        verify(cohortRepository).findById(nonExistentId);
        verify(jobOrchestratorClient, never()).deleteJob(any());
    }

    @Test
    @DisplayName("updateStatus - Should update cohort status successfully")
    void testUpdateStatus_Success() {
        when(cohortRepository.findById(cohortId)).thenReturn(Optional.of(cohortEntity));
        when(cohortRepository.save(any(CohortEntity.class))).thenReturn(cohortEntity);

        cohortService.updateStatus(cohortId, CohortStatus.RUNNING);

        verify(cohortRepository).findById(cohortId);
        verify(cohortRepository).save(argThat(entity -> entity.getStatus() == CohortStatus.RUNNING));
    }

    @Test
    @DisplayName("handleJobStatusUpdate - Should update status from RUNNING")
    void testHandleJobStatusUpdate_Running() {
        when(cohortRepository.findById(cohortId)).thenReturn(Optional.of(cohortEntity));
        when(jobDeploymentRepository.findTopByCohortIdOrderByCreatedAtDesc(cohortId))
                .thenReturn(Optional.empty());
        when(cohortRepository.save(any(CohortEntity.class))).thenReturn(cohortEntity);
        when(jobDeploymentRepository.save(any(JobDeploymentEntity.class)))
                .thenReturn(JobDeploymentEntity.builder().build());

        cohortService.handleJobStatusUpdate(cohortId, "RUNNING", "flink-job-123", null, null);

        verify(cohortRepository).save(argThat(entity -> entity.getStatus() == CohortStatus.RUNNING));
    }

    @Test
    @DisplayName("handleJobStatusUpdate - Should update status from FAILED")
    void testHandleJobStatusUpdate_Failed() {
        when(cohortRepository.findById(cohortId)).thenReturn(Optional.of(cohortEntity));
        when(jobDeploymentRepository.findTopByCohortIdOrderByCreatedAtDesc(cohortId))
                .thenReturn(Optional.empty());
        when(cohortRepository.save(any(CohortEntity.class))).thenReturn(cohortEntity);
        when(jobDeploymentRepository.save(any(JobDeploymentEntity.class)))
                .thenReturn(JobDeploymentEntity.builder().build());

        cohortService.handleJobStatusUpdate(cohortId, "FAILED", null, null, "Job failed");

        verify(cohortRepository).save(argThat(entity -> entity.getStatus() == CohortStatus.FAILED));
        verify(jobDeploymentRepository).save(argThat(deployment ->
                deployment.getErrorMessage().equals("Job failed")));
    }

    @Test
    @DisplayName("handleJobStatusUpdate - Should persist savepoint path")
    void testHandleJobStatusUpdate_SavepointPath() {
        when(cohortRepository.findById(cohortId)).thenReturn(Optional.of(cohortEntity));
        when(jobDeploymentRepository.findTopByCohortIdOrderByCreatedAtDesc(cohortId))
                .thenReturn(Optional.empty());
        when(cohortRepository.save(any(CohortEntity.class))).thenReturn(cohortEntity);
        when(jobDeploymentRepository.save(any(JobDeploymentEntity.class)))
                .thenReturn(JobDeploymentEntity.builder().build());

        cohortService.handleJobStatusUpdate(cohortId, "PAUSED", null, "/savepoints/path", null);

        verify(jobDeploymentRepository).save(argThat(deployment ->
                deployment.getSavepointPath().equals("/savepoints/path")));
    }

    @Test
    @DisplayName("handleJobStatusUpdate - Should ignore unknown cohort")
    void testHandleJobStatusUpdate_UnknownCohort() {
        UUID unknownId = UUID.randomUUID();
        when(cohortRepository.findById(unknownId)).thenReturn(Optional.empty());

        cohortService.handleJobStatusUpdate(unknownId, "RUNNING", null, null, null);

        verify(cohortRepository, never()).save(any());
    }
}

