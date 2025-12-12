package com.cred.cohort.admin.service;

import com.cred.cohort.admin.entity.CohortEntity;
import com.cred.cohort.admin.event.CohortCreatedEvent;
import com.cred.cohort.admin.metrics.AdminMetrics;
import com.cred.cohort.admin.repository.CohortRepository;
import com.cred.cohort.common.model.CohortStatus;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Service responsible for async deployment of cohorts after creation.
 * Uses transactional event listeners to ensure cohort is persisted before deployment.
 * 
 * Deployment happens AFTER the transaction commits, ensuring:
 * 1. Cohort is visible in database
 * 2. No race conditions
 * 3. Clean transaction boundaries
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CohortDeploymentService {

    private final CohortRepository cohortRepository;
    private final JobOrchestratorClient jobOrchestratorClient;
    private final AdminMetrics metrics;

    /**
     * Handle cohort created event - triggered AFTER transaction commits.
     * Runs asynchronously to not block the original request.
     * 
     * @param event The cohort created event
     */
    @Async("cohortDeploymentExecutor")
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void handleCohortCreated(CohortCreatedEvent event) {
        log.info("Handling cohort created event for cohort: {} ({})", 
            event.getCohortId(), event.getCohortName());
        
        long startTime = System.currentTimeMillis();
        metrics.recordDeploymentAttempt();
        
        try {
            // Deploy the job - this happens in a separate transaction
            // after the cohort creation transaction has committed
            deployJob(event.getCohortId());
            
            long duration = System.currentTimeMillis() - startTime;
            metrics.recordDeploymentSuccess(duration);
            
        } catch (Exception e) {
            log.error("Failed to deploy job for cohort: {} ({})", 
                event.getCohortId(), event.getCohortName(), e);
            
            metrics.recordDeploymentFailure(e.getClass().getSimpleName());
            
            // Update cohort status to FAILED in a new transaction
            markDeploymentFailed(event.getCohortId(), e.getMessage());
        }
    }

    /**
     * Deploy the Flink job for a cohort.
     * This method is NOT transactional - it just makes REST call to orchestrator.
     */
    private void deployJob(java.util.UUID cohortId) {
        log.info("Initiating job deployment for cohort: {}", cohortId);
        
        try {
            // Make REST call to orchestrator
            // Orchestrator will handle async deployment and send status updates via Kafka
            jobOrchestratorClient.deployJob(cohortId);
            
            log.info("Job deployment initiated successfully for cohort: {}", cohortId);
            
        } catch (Exception e) {
            log.error("Failed to initiate job deployment for cohort: {}", cohortId, e);
            throw e; // Re-throw to trigger failure handling
        }
    }

    /**
     * Mark deployment as failed in a NEW transaction.
     * This ensures the status update is persisted even if other transactions fail.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void markDeploymentFailed(java.util.UUID cohortId, String errorMessage) {
        log.warn("Marking cohort {} deployment as FAILED: {}", cohortId, errorMessage);
        
        try {
            CohortEntity entity = cohortRepository.findById(cohortId).orElse(null);
            if (entity != null) {
                entity.setStatus(CohortStatus.FAILED);
                cohortRepository.save(entity);
                log.info("Updated cohort {} status to FAILED", cohortId);
            } else {
                log.error("Cohort {} not found when trying to mark as FAILED", cohortId);
            }
        } catch (Exception e) {
            log.error("Failed to update cohort {} status to FAILED", cohortId, e);
            // Swallow exception - this is a best-effort status update
        }
    }
}

