package com.cred.cohort.admin.metrics;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import lombok.Getter;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Centralized metrics for cohort admin service.
 */
@Component
@Getter
public class AdminMetrics {

    private final Counter deploymentTotal;
    private final Counter deploymentFailed;
    private final Counter validationErrors;
    private final Timer deploymentDuration;
    private final AtomicInteger activeCohorts;
    private final MeterRegistry meterRegistry;

    public AdminMetrics(MeterRegistry meterRegistry) {
        this.meterRegistry = meterRegistry;
        this.activeCohorts = new AtomicInteger(0);

        // Counter metrics
        this.deploymentTotal = Counter.builder("cohort_deployment_total")
                .description("Total cohort deployments")
                .register(meterRegistry);

        this.deploymentFailed = Counter.builder("cohort_deployment_failed_total")
                .description("Failed cohort deployments")
                .register(meterRegistry);

        this.validationErrors = Counter.builder("cohort_validation_errors_total")
                .description("Rule validation errors")
                .tag("error_code", "validation_failed")
                .register(meterRegistry);

        // Timer metrics
        this.deploymentDuration = Timer.builder("cohort_admin_deployment_duration_seconds")
                .description("Cohort deployment duration")
                .register(meterRegistry);

        // Gauge for active cohorts
        Gauge.builder("cohort_admin_cohorts_active", activeCohorts, AtomicInteger::get)
                .description("Number of active cohorts")
                .register(meterRegistry);
    }

    public void recordDeploymentAttempt() {
        deploymentTotal.increment();
    }

    public void recordDeploymentSuccess(long durationMs) {
        deploymentDuration.record(durationMs, TimeUnit.MILLISECONDS);
        activeCohorts.incrementAndGet();
    }

    public void recordDeploymentFailure(String errorCode) {
        deploymentFailed.increment();
        Counter.builder("cohort_deployment_failed_total")
                .description("Failed cohort deployments")
                .tag("error_code", errorCode)
                .register(meterRegistry)
                .increment();
    }

    public void recordValidationError(String errorCode) {
        Counter.builder("cohort_validation_errors_total")
                .description("Rule validation errors")
                .tag("error_code", errorCode)
                .register(meterRegistry)
                .increment();
    }

    public void recordCohortDeleted() {
        activeCohorts.decrementAndGet();
    }

    public void setActiveCohorts(int count) {
        activeCohorts.set(count);
    }
}

