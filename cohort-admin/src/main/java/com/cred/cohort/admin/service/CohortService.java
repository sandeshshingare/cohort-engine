package com.cred.cohort.admin.service;

import com.cred.cohort.admin.entity.CohortEntity;
import com.cred.cohort.admin.entity.JobDeploymentEntity;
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
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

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

    public CohortResponse createCohort(CohortDefinition definition, String createdBy) {
        log.info("Creating cohort: {}", definition.getName());

        // Check for duplicate name (in separate transaction to avoid rollback)
        if (checkDuplicateName(definition.getName())) {
            throw new ValidationException("name", "DUPLICATE_NAME",
                    "Cohort with name already exists: " + definition.getName());
        }

        // Validate rule
        ruleValidationService.validate(definition.getRule());

        // Validate rule is not null
        if (definition.getRule() == null) {
            throw new ValidationException("rule", "MISSING_RULE", "Rule is required");
        }
        
        // Serialize rule to JSON
        String ruleJson;
        try {
            ruleJson = objectMapper.writeValueAsString(definition.getRule());
        } catch (JsonProcessingException e) {
            log.error("Failed to serialize rule for cohort: {}", definition.getName(), e);
            throw new RuntimeException("Failed to serialize rule", e);
        }

        // Create and save entity in a separate transaction to ensure it's committed
        UUID cohortId = saveCohortEntity(definition, ruleJson, createdBy);
        log.info("Cohort saved with id: {}", cohortId);
        
        // Verify cohort is visible before deploying (with retries)
        verifyCohortVisible(cohortId);
        
        // Additional delay to ensure transaction is fully committed and visible to Flink job
        try {
            Thread.sleep(500); // Small delay for visibility
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            updateCohortStatusAfterFailure(cohortId, "Interrupted while waiting for transaction commit");
            throw new RuntimeException("Interrupted while waiting for transaction commit", e);
        }
        
        // Deploy job asynchronously - return immediately, deployment happens in background
        // Status updates will be sent via Kafka listener
        try {
            log.info("Initiating async job deployment for cohort: {}", cohortId);
            jobOrchestratorClient.deployJob(cohortId); // Non-blocking, returns immediately
            log.info("Job deployment initiated for cohort: {}, status will be updated via Kafka", cohortId);
        } catch (Exception e) {
            log.error("Failed to initiate job deployment for cohort: {}", cohortId, e);
            updateCohortStatusAfterFailure(cohortId, e.getMessage());
            // Don't throw - cohort is saved, user can retry deployment later
            log.warn("Cohort {} saved but deployment failed. User can retry deployment.", cohortId);
        }
        
        // Return the cohort immediately with DEPLOYING status
        CohortEntity entity = cohortRepository.findById(cohortId).orElse(null);
        if (entity == null) {
            throw new RuntimeException("Cohort not found after save: " + cohortId);
        }
        return cohortMapper.toResponse(entity);
    }
    
    @Transactional(readOnly = true)
    private boolean checkDuplicateName(String name) {
        return cohortRepository.existsByName(name);
    }
    
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.REQUIRES_NEW)
    private UUID saveCohortEntity(CohortDefinition definition, String ruleJson, String createdBy) {
        CohortEntity entity = CohortEntity.builder()
                .name(definition.getName())
                .description(definition.getDescription())
                .rule(ruleJson)
                .ttlSeconds(definition.getTtlSeconds())
                .status(CohortStatus.DEPLOYING)
                .createdBy(createdBy)
                .build();
        entity = cohortRepository.save(entity);
        // Flush to ensure it's written to database
        cohortRepository.flush();
        return entity.getId();
    }
    
    @Transactional(readOnly = true)
    private void verifyCohortVisible(UUID cohortId) {
        // Try to read the cohort with retries to ensure it's visible
        for (int i = 0; i < 5; i++) {
            CohortEntity entity = cohortRepository.findById(cohortId).orElse(null);
            if (entity != null) {
                log.info("Cohort {} is visible (attempt {})", cohortId, i + 1);
                return;
            }
            try {
                Thread.sleep(100);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new RuntimeException("Interrupted while verifying cohort visibility", e);
            }
        }
        throw new RuntimeException("Cohort not visible after save: " + cohortId);
    }
    
    @Transactional
    private void updateCohortStatusAfterFailure(UUID cohortId, String errorMessage) {
        CohortEntity entity = cohortRepository.findById(cohortId).orElse(null);
        if (entity != null) {
            entity.setStatus(CohortStatus.FAILED);
            cohortRepository.save(entity);
            updateJobDeployment(cohortId, CohortStatus.FAILED, null, null, errorMessage);
        }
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
