package com.cred.cohort.admin.config;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthIndicator;
import org.springframework.boot.actuate.health.Status;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.sql.Connection;

/**
 * Custom health indicator for cohort-admin service.
 * Checks database connectivity and orchestrator availability.
 */
@Slf4j
@Component("cohortAdminHealthIndicator")
@RequiredArgsConstructor
public class CohortAdminHealthIndicator implements HealthIndicator {

    private final DataSource dataSource;
    private final JobOrchestratorHealthIndicator orchestratorHealthIndicator;

    @Override
    public Health health() {
        Health.Builder builder = new Health.Builder();
        
        // Check database connectivity
        try (Connection connection = dataSource.getConnection()) {
            if (connection.isValid(2)) {
                builder.withDetail("database", "UP");
            } else {
                builder.down().withDetail("database", "DOWN");
                return builder.build();
            }
        } catch (Exception e) {
            log.warn("Database health check failed", e);
            builder.down().withDetail("database", "DOWN").withDetail("error", e.getMessage());
            return builder.build();
        }

        // Check orchestrator availability
        Health orchestratorHealth = orchestratorHealthIndicator.health();
        builder.withDetail("orchestrator", orchestratorHealth.getStatus().getCode());
        
        if (orchestratorHealth.getStatus() == Status.DOWN) {
            // Return degraded status if orchestrator is down but database is up
            return Health.status(new Status("DEGRADED", "Orchestrator unavailable"))
                .withDetail("database", "UP")
                .withDetail("orchestrator", orchestratorHealth.getDetails())
                .build();
        }

        return builder.up().build();
    }
}

