package com.cred.cohort.consumer.metrics;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.DistributionSummary;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import lombok.Getter;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.concurrent.TimeUnit;

/**
 * Centralized metrics for membership consumer service.
 * All metrics follow Prometheus naming conventions.
 */
@Component
@Getter
public class ConsumerMetrics {

    private final Counter recordsConsumed;
    private final Counter redisWriteErrors;
    private final Timer processingDuration;
    private final Timer redisWriteDuration;
    private final DistributionSummary batchSize;
    private final MeterRegistry meterRegistry;

    public ConsumerMetrics(MeterRegistry meterRegistry) {
        this.meterRegistry = meterRegistry;

        // Counter metrics
        this.recordsConsumed = Counter.builder("cohort_consumer_records_consumed_total")
                .description("Total number of Kafka records consumed")
                .register(meterRegistry);

        this.redisWriteErrors = Counter.builder("cohort_consumer_redis_write_errors_total")
                .description("Total Redis write errors")
                .register(meterRegistry);

        // Timer metrics with histogram buckets for percentile calculation
        this.processingDuration = Timer.builder("cohort_consumer_processing_duration_seconds")
                .description("Batch processing duration")
                .publishPercentileHistogram()
                .serviceLevelObjectives(
                    Duration.ofMillis(10),
                    Duration.ofMillis(50),
                    Duration.ofMillis(100),
                    Duration.ofMillis(250),
                    Duration.ofMillis(500),
                    Duration.ofSeconds(1),
                    Duration.ofSeconds(2)
                )
                .register(meterRegistry);

        this.redisWriteDuration = Timer.builder("cohort_consumer_redis_write_duration_seconds")
                .description("Redis write operation duration")
                .publishPercentileHistogram()
                .register(meterRegistry);

        // Distribution summary for batch size with histogram buckets
        this.batchSize = DistributionSummary.builder("cohort_consumer_batch_size")
                .description("Batch size distribution")
                .publishPercentileHistogram()
                .serviceLevelObjectives(1.0, 10.0, 50.0, 100.0, 250.0, 500.0, 1000.0)
                .register(meterRegistry);
    }

    public void recordBatchProcessed(int batchSize, long durationMs) {
        recordsConsumed.increment(batchSize);
        processingDuration.record(durationMs, TimeUnit.MILLISECONDS);
        this.batchSize.record(batchSize);
    }

    public void recordMembershipUpdate(String cohortId, long durationMs) {
        // Record with cohort_id tag for per-cohort tracking
        Counter.builder("cohort_membership_updates_total")
                .description("Total membership updates written to Redis")
                .tag("cohort_id", cohortId)
                .register(meterRegistry)
                .increment();
        
        Counter.builder("cohort_membership_additions_total")
                .description("Total membership additions")
                .tag("cohort_id", cohortId)
                .register(meterRegistry)
                .increment();
        
        redisWriteDuration.record(durationMs, TimeUnit.MILLISECONDS);
    }

    public void recordMembershipExpiration(String cohortId) {
        Counter.builder("cohort_membership_expirations_total")
                .description("Total membership expirations")
                .tag("cohort_id", cohortId)
                .register(meterRegistry)
                .increment();
    }

    public void recordProcessingError(String errorType) {
        Counter.builder("cohort_consumer_errors_total")
                .description("Total consumer processing errors")
                .tag("error_type", errorType)
                .register(meterRegistry)
                .increment();
    }

    public void recordRedisWriteError() {
        redisWriteErrors.increment();
    }
}

