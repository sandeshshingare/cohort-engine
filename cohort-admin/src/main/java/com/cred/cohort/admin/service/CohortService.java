package com.cred.cohort.admin.service;

import com.cred.cohort.admin.entity.CohortEntity;
import com.cred.cohort.admin.entity.JobDeploymentEntity;
import com.cred.cohort.admin.event.CohortCreatedEvent;
import com.cred.cohort.admin.mapper.CohortMapper;
import com.cred.cohort.admin.repository.CohortRepository;
import com.cred.cohort.admin.repository.JobDeploymentRepository;
import com.cred.cohort.common.dto.CohortResponse;
import com.cred.cohort.common.exception.CohortNotFoundException;
import com.cred.cohort.common.exception.ValidationException;
import com.cred.cohort.common.model.CohortDefinition;
import com.cred.cohort.common.model.CohortStatus;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class CohortService {

    private final CohortRepository cohortRepository;
    private final JobDeploymentRepository jobDeploymentRepository;
    private final RuleValidationService ruleValidationService;
    private final JobOrchestratorClient jobOrchestratorClient;
    private final CohortDeletionPublisher cohortDeletionPublisher;
    private final CohortMapper cohortMapper;
    private final ObjectMapper objectMapper;
    private final ApplicationEventPublisher eventPublisher;
    private final com.cred.cohort.admin.metrics.AdminMetrics metrics;

    /**
     * Create a new cohort with proper transactional boundaries.
     * 
     * Changes from old implementation:
     * 1. Single transaction - no REQUIRES_NEW complexity
     * 2. No Thread.sleep or manual retries
     * 3. Proper unique constraint handling via database
     * 4. Event-driven deployment (fires AFTER commit)
     * 5. Clean separation of concerns
     * 
     * Flow:
     * 1. Validate rule (fails fast if invalid)
     * 2. Save cohort in DEPLOYING status
     * 3. Transaction commits
     * 4. CohortCreatedEvent published (triggers async deployment)
     * 5. Return immediately with response
     */
    @Transactional
    public CohortResponse createCohort(CohortDefinition definition, String createdBy) {
        log.info("Creating cohort: {}", definition.getName());

        // Validate rule first (fail fast)
        if (definition.getRule() == null) {
            throw new ValidationException("rule", "MISSING_RULE", "Rule is required");
        }
        ruleValidationService.validate(definition.getRule());
        
        // Serialize rule to JSON
        String ruleJson;
        try {
            ruleJson = objectMapper.writeValueAsString(definition.getRule());
        } catch (JsonProcessingException e) {
            log.error("Failed to serialize rule for cohort: {}", definition.getName(), e);
            throw new RuntimeException("Failed to serialize rule", e);
        }

        // Create and save entity
        // Database unique constraint will prevent duplicates
        CohortEntity entity;
        try {
            entity = CohortEntity.builder()
                    .name(definition.getName())
                    .description(definition.getDescription())
                    .rule(ruleJson)
                    .ttlSeconds(definition.getTtlSeconds())
                    .status(CohortStatus.DEPLOYING)
                    .createdBy(createdBy)
                    .build();
            entity = cohortRepository.saveAndFlush(entity);
            
            log.info("Cohort created with id: {}", entity.getId());
            
        } catch (DataIntegrityViolationException e) {
            // Unique constraint violation
            log.warn("Duplicate cohort name detected: {}", definition.getName());
            throw new ValidationException("name", "DUPLICATE_NAME",
                    "Cohort with name already exists: " + definition.getName());
        }
        
        // Publish domain event - will trigger async deployment AFTER transaction commits
        // This ensures cohort is fully persisted and visible before deployment starts
        CohortCreatedEvent event = new CohortCreatedEvent(
            entity.getId(),
            entity.getName(),
            Instant.now(),
            createdBy
        );
        eventPublisher.publishEvent(event);
        
        log.info("Published CohortCreatedEvent for cohort: {} ({})", entity.getId(), entity.getName());
        
        // Return immediately with DEPLOYING status
        // Actual deployment happens asynchronously
        // Status updates will come via Kafka
        return cohortMapper.toResponse(entity);
    }

    @Transactional(readOnly = true)
    public CohortResponse getCohort(UUID id) {
        CohortEntity entity = cohortRepository.findById(id)
                .orElseThrow(() -> new CohortNotFoundException(id));

        CohortResponse response = cohortMapper.toResponse(entity);

        // Optionally fetch live job status
        try {
            var jobStatus = jobOrchestratorClient.getJobStatus(id);
            if (jobStatus != null) {
                // Could enrich response with job details
            }
        } catch (Exception e) {
            // Ignore - just return cohort without job status
        }

        return response;
    }

    @Transactional(readOnly = true)
    public CohortResponse getCohortByName(String name) {
        return cohortRepository.findByName(name)
                .map(cohortMapper::toResponse)
                .orElseThrow(() -> new CohortNotFoundException(name));
    }

    @Transactional(readOnly = true)
    public List<CohortResponse> listCohorts() {
        return cohortRepository.findAll().stream()
                .filter(c -> c.getStatus() != CohortStatus.DELETED)
                .map(cohortMapper::toResponse)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public List<CohortResponse> listCohortsByStatus(CohortStatus status) {
        return cohortRepository.findByStatus(status).stream()
                .map(cohortMapper::toResponse)
                .collect(Collectors.toList());
    }

    @Transactional
    public void pauseCohort(UUID id) {
        CohortEntity entity = cohortRepository.findById(id)
                .orElseThrow(() -> new CohortNotFoundException(id));

        if (entity.getStatus() != CohortStatus.RUNNING) {
            throw new ValidationException("status", "INVALID_STATE",
                    "Can only pause running cohorts. Current status: " + entity.getStatus());
        }

        // Keep status as RUNNING until pause completes - status will be updated to PAUSED via Kafka listener
        // This avoids showing misleading DEPLOYING status during pause operations
        try {
            // Initiate async pause operation - status updates will come via Kafka listener
            jobOrchestratorClient.pauseJob(id);
            log.info("Pause operation initiated for cohort: {}, status will be updated to PAUSED asynchronously via Kafka", id);
        } catch (Exception e) {
            // If initiation fails, update status to FAILED immediately
            entity.setStatus(CohortStatus.FAILED);
            cohortRepository.save(entity);
            log.error("Failed to initiate pause for cohort: {}", id, e);
            throw new RuntimeException("Failed to initiate pause: " + e.getMessage(), e);
        }
    }

    @Transactional
    public void resumeCohort(UUID id) {
        CohortEntity entity = cohortRepository.findById(id)
                .orElseThrow(() -> new CohortNotFoundException(id));

        if (entity.getStatus() != CohortStatus.PAUSED) {
            throw new ValidationException("status", "INVALID_STATE",
                    "Can only resume paused cohorts. Current status: " + entity.getStatus());
        }

        // Get savepoint path from last deployment if available
        String savepointPath = jobDeploymentRepository.findTopByCohortIdOrderByCreatedAtDesc(id)
                .map(JobDeploymentEntity::getSavepointPath)
                .orElse(null);

        // Keep status as PAUSED until resume completes - status will be updated to RUNNING via Kafka listener
        // This avoids showing misleading DEPLOYING status during resume operations
        try {
            // Initiate async resume operation - status updates will come via Kafka listener
            jobOrchestratorClient.resumeJob(id, savepointPath);
            log.info("Resume operation initiated for cohort: {} (savepoint: {}), status will be updated to RUNNING asynchronously via Kafka", 
                id, savepointPath != null ? savepointPath : "none");
        } catch (Exception e) {
            // If initiation fails, update status to FAILED immediately
            entity.setStatus(CohortStatus.FAILED);
            cohortRepository.save(entity);
            log.error("Failed to initiate resume for cohort: {}", id, e);
            throw new RuntimeException("Failed to initiate resume: " + e.getMessage(), e);
        }
    }

    @Transactional
    public void deleteCohort(UUID id) {
        CohortEntity entity = cohortRepository.findById(id)
                .orElseThrow(() -> new CohortNotFoundException(id));

        // Delete job first
        jobOrchestratorClient.deleteJob(id);

        // Mark as deleted (soft delete)
        entity.setStatus(CohortStatus.DELETED);
        cohortRepository.save(entity);
        
        // Publish deletion event for async Redis cleanup
        cohortDeletionPublisher.publishDeletion(id.toString());
        
        log.info("Cohort marked for deletion: {}", id);
    }

    @Transactional
    public void updateStatus(UUID id, CohortStatus status) {
        CohortEntity entity = cohortRepository.findById(id)
                .orElseThrow(() -> new CohortNotFoundException(id));
        entity.setStatus(status);
        cohortRepository.save(entity);
        log.info("Cohort {} status updated to: {}", id, status);
    }

    /**
     * Called by job orchestrator to notify status changes.
     * @deprecated Use {@link #handleJobStatusUpdate(UUID, String, String, String)} instead
     */
    @Deprecated
    @Transactional
    public void handleJobStatusUpdate(UUID cohortId, String status) {
        handleJobStatusUpdate(cohortId, status, null, null, null);
    }

    /**
     * Called by job orchestrator to notify status changes with job details.
     */
    @Transactional
    public void handleJobStatusUpdate(UUID cohortId, String status, String flinkJobId, String savepointPath, String errorMessage) {
        try {
            CohortEntity entity = cohortRepository.findById(cohortId)
                    .orElse(null);

            if (entity == null) {
                log.warn("Received status update for unknown cohort: {}", cohortId);
                return;
            }

            CohortStatus newStatus = switch (status) {
                case "RUNNING" -> CohortStatus.RUNNING;
                case "PAUSED" -> CohortStatus.PAUSED;
                case "FAILED" -> CohortStatus.FAILED;
                case "DELETED" -> CohortStatus.DELETED;
                default -> entity.getStatus();
            };

            if (newStatus != entity.getStatus()) {
                entity.setStatus(newStatus);
                cohortRepository.save(entity);
                log.info("Cohort {} status updated to {} from job notification", cohortId, newStatus);
            }

            // Persist job deployment details including error message
            updateJobDeployment(cohortId, newStatus, flinkJobId, savepointPath, errorMessage);
        } catch (Exception e) {
            log.error("Failed to handle job status update for cohort: {}", cohortId, e);
        }
    }

    private void updateJobDeployment(UUID cohortId, CohortStatus status, String flinkJobId, String savepointPath, String errorMessage) {
        JobDeploymentEntity deployment = jobDeploymentRepository.findTopByCohortIdOrderByCreatedAtDesc(cohortId)
                .orElseGet(() -> JobDeploymentEntity.builder()
                        .cohortId(cohortId)
                        .build());

        deployment.setStatus(status);
        if (flinkJobId != null) {
            deployment.setFlinkJobId(flinkJobId);
        }
        if (savepointPath != null) {
            deployment.setSavepointPath(savepointPath);
            log.info("Persisted savepoint path for cohort {}: {}", cohortId, savepointPath);
        }
        if (errorMessage != null) {
            deployment.setErrorMessage(errorMessage);
            log.info("Persisted error message for cohort {}: {}", cohortId, errorMessage);
        }

        jobDeploymentRepository.save(deployment);
    }
}
