package com.cred.cohort.orchestrator.config;

import com.cred.cohort.orchestrator.service.FlinkRestClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthIndicator;
import org.springframework.stereotype.Component;

/**
 * Health indicator for Flink cluster connectivity.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class FlinkHealthIndicator implements HealthIndicator {

    private final FlinkRestClient flinkRestClient;

    @Override
    public Health health() {
        try {
            boolean available = flinkRestClient.isClusterAvailable();
            if (available) {
                return Health.up()
                    .withDetail("flink", "UP")
                    .withDetail("status", "Cluster is available")
                    .build();
            } else {
                return Health.down()
                    .withDetail("flink", "DOWN")
                    .withDetail("status", "Cluster is not available")
                    .build();
            }
        } catch (Exception e) {
            log.warn("Flink health check failed", e);
            return Health.down()
                .withDetail("flink", "DOWN")
                .withDetail("error", e.getMessage())
                .build();
        }
    }
}

