package com.cred.cohort.admin.service;

import com.cred.cohort.admin.entity.CohortEntity;
import com.cred.cohort.admin.repository.CohortRepository;
import com.cred.cohort.common.model.CohortStatus;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

/**
 * Background service that cleans up cohorts stuck in transitional states.
 * 
 * Handles scenarios where:
 * - Deployment initiated but never completed (stuck in DEPLOYING > 5 minutes)
 * - Orchestrator crashed during operation
 * - Kafka messages lost
 * 
 * Runs every 2 minutes and marks stuck cohorts as FAILED.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CohortCleanupService {

    private final CohortRepository cohortRepository;

    @Value("${cohort.cleanup.deploying-timeout-minutes:5}")
    private long deployingTimeoutMinutes;

    @Value("${cohort.cleanup.enabled:true}")
    private boolean cleanupEnabled;

    /**
     * Clean up cohorts stuck in DEPLOYING state.
     * Runs every 2 minutes (120,000 ms).
     */
    @Scheduled(fixedDelay = 120_000, initialDelay = 60_000)
    @Transactional
    public void cleanupStuckCohorts() {
        if (!cleanupEnabled) {
            log.debug("Cohort cleanup is disabled");
            return;
        }

        try {
            // Find cohorts stuck in DEPLOYING
            List<CohortEntity> stuckCohorts = cohortRepository.findByStatus(CohortStatus.DEPLOYING);
            
            if (stuckCohorts.isEmpty()) {
                log.debug("No stuck cohorts found");
                return;
            }

            Instant now = Instant.now();
            int cleanedCount = 0;

            for (CohortEntity cohort : stuckCohorts) {
                Duration timeInDeploying = Duration.between(cohort.getCreatedAt(), now);
                
                // If stuck in DEPLOYING for more than configured timeout
                if (timeInDeploying.toMinutes() > deployingTimeoutMinutes) {
                    log.warn("Found cohort stuck in DEPLOYING: {} (id: {}, duration: {} minutes)",
                        cohort.getName(), cohort.getId(), timeInDeploying.toMinutes());
                    
                    // Mark as FAILED
                    cohort.setStatus(CohortStatus.FAILED);
                    cohortRepository.save(cohort);
                    
                    cleanedCount++;
                    
                    log.info("Marked cohort {} as FAILED due to timeout (stuck for {} minutes)",
                        cohort.getId(), timeInDeploying.toMinutes());
                }
            }

            if (cleanedCount > 0) {
                log.info("Cleanup completed: marked {} cohorts as FAILED", cleanedCount);
            }

        } catch (Exception e) {
            log.error("Error during cohort cleanup", e);
            // Don't throw - allow scheduled task to continue
        }
    }

    /**
     * Get statistics about stuck cohorts (for monitoring/health checks).
     */
    @Transactional(readOnly = true)
    public StuckCohortStats getStuckCohortStats() {
        List<CohortEntity> deploying = cohortRepository.findByStatus(CohortStatus.DEPLOYING);
        
        long stuckCount = 0;
        Instant now = Instant.now();
        
        for (CohortEntity cohort : deploying) {
            Duration timeInDeploying = Duration.between(cohort.getCreatedAt(), now);
            if (timeInDeploying.toMinutes() > deployingTimeoutMinutes) {
                stuckCount++;
            }
        }
        
        return new StuckCohortStats(deploying.size(), stuckCount);
    }

    public record StuckCohortStats(long totalDeploying, long stuckCount) {}
}

