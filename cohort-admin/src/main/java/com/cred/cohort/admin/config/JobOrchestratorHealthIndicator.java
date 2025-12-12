package com.cred.cohort.admin.config;

import com.cred.cohort.admin.service.JobOrchestratorClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthIndicator;
import org.springframework.stereotype.Component;

/**
 * Health indicator for job orchestrator service connectivity.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class JobOrchestratorHealthIndicator implements HealthIndicator {

    private final JobOrchestratorClient jobOrchestratorClient;

    @Override
    public Health health() {
        try {
            boolean available = jobOrchestratorClient.isOrchestratorAvailable();
            if (available) {
                return Health.up()
                    .withDetail("status", "Available")
                    .build();
            } else {
                return Health.down()
                    .withDetail("status", "Unavailable")
                    .withDetail("message", "Job orchestrator service is not responding")
                    .build();
            }
        } catch (Exception e) {
            log.warn("Failed to check orchestrator health", e);
            return Health.down()
                .withDetail("status", "Error")
                .withDetail("error", e.getMessage())
                .build();
        }
    }
}

