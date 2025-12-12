package com.cred.cohort.query.metrics;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.DistributionSummary;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import lombok.Getter;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.concurrent.TimeUnit;

/**
 * Centralized metrics for query API service.
 */
@Component
@Getter
public class QueryMetrics {

    private final Counter userLookups;
    private final Counter queryErrors;
    private final Timer queryDuration;
    private final DistributionSummary batchSize;
    private final MeterRegistry meterRegistry;

    public QueryMetrics(MeterRegistry meterRegistry) {
        this.meterRegistry = meterRegistry;

        // Counter metrics
        this.userLookups = Counter.builder("cohort_query_user_lookups")
                .description("Total user cohort lookups")
                .register(meterRegistry);

        this.queryErrors = Counter.builder("cohort_query_errors")
                .description("Total query errors")
                .tag("error_type", "unknown")
                .register(meterRegistry);

        // Timer metrics
        this.queryDuration = Timer.builder("cohort_query_duration_seconds")
                .description("Query latency")
                .register(meterRegistry);

        // Batch size distribution
        this.batchSize = DistributionSummary.builder("cohort_query_batch_size")
                .description("Batch query size distribution")
                .publishPercentileHistogram()
                .serviceLevelObjectives(1.0, 5.0, 10.0, 25.0, 50.0, 100.0, 250.0, 500.0)
                .register(meterRegistry);
    }

    public void recordUserLookup(int cohortCount, long durationMs) {
        userLookups.increment();
        queryDuration.record(durationMs, TimeUnit.MILLISECONDS);
        batchSize.record(cohortCount);
    }

    public void recordBatchQuery(int userCount, long durationMs) {
        userLookups.increment(userCount);
        queryDuration.record(durationMs, TimeUnit.MILLISECONDS);
        batchSize.record(userCount);
    }

    public void recordRedisCommand(String command, long durationMs) {
        Timer.builder("redis_command_duration_seconds")
                .description("Redis command latency")
                .tag("cmd", command)
                .publishPercentileHistogram()
                .serviceLevelObjectives(
                    Duration.ofMillis(1),
                    Duration.ofMillis(5),
                    Duration.ofMillis(10),
                    Duration.ofMillis(25),
                    Duration.ofMillis(50),
                    Duration.ofMillis(100)
                )
                .register(meterRegistry)
                .record(durationMs, TimeUnit.MILLISECONDS);
    }

    public void recordQueryError(String errorType) {
        Counter.builder("cohort_query_errors")
                .description("Total query errors")
                .tag("error_type", errorType)
                .register(meterRegistry)
                .increment();
    }
}

