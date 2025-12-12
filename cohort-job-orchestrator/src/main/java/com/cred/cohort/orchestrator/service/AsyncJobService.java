package com.cred.cohort.orchestrator.service;

import io.micrometer.core.instrument.MeterRegistry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.util.concurrent.CompletableFuture;

/**
 * Service for handling async job operations with proper error handling and monitoring.
 * 
 * All methods use @Async to leverage the managed thread pool configured in AsyncConfiguration.
 * Operations return CompletableFuture for better composability and error handling.
 * 
 * Error Handling Strategy:
 * - Log all exceptions with full context
 * - Update metrics for monitoring/alerting
 * - Notify via Kafka (handled by FlinkJobManager)
 * - DO NOT throw exceptions (would break async chain)
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AsyncJobService {

    private final FlinkJobManager flinkJobManager;
    private final MeterRegistry meterRegistry;

    /**
     * Pause a job asynchronously.
     * This is a long-running operation (savepoint creation + job stop).
     * 
     * @param cohortId Cohort ID to pause
     * @return CompletableFuture that completes when pause operation finishes
     */
    @Async("jobOperationExecutor")
    public CompletableFuture<Void> pauseJobAsync(String cohortId) {
        log.info("Starting async pause operation for cohort: {}", cohortId);
        long startTime = System.currentTimeMillis();
        
        try {
            // Actual pause operation (includes savepoint + job stop)
            flinkJobManager.pauseJob(cohortId);
            
            long duration = System.currentTimeMillis() - startTime;
            log.info("Async pause operation completed for cohort: {} in {}ms", cohortId, duration);
            
            // Record success metrics
            meterRegistry.counter("job.operations.pause.success").increment();
            meterRegistry.timer("job.operations.pause.duration")
                .record(duration, java.util.concurrent.TimeUnit.MILLISECONDS);
            
            return CompletableFuture.completedFuture(null);
            
        } catch (Exception e) {
            long duration = System.currentTimeMillis() - startTime;
            log.error("Async pause operation failed for cohort: {} after {}ms", cohortId, duration, e);
            
            // Record failure metrics
            meterRegistry.counter("job.operations.pause.failure",
                "error_type", e.getClass().getSimpleName()
            ).increment();
            
            // Note: FlinkJobManager already sends failure notification via Kafka
            // No need to duplicate that here
            
            // Return failed future with exception
            return CompletableFuture.failedFuture(e);
        }
    }

    /**
     * Resume a job asynchronously from savepoint.
     * This is a long-running operation (job submission + wait for RUNNING).
     * 
     * @param cohortId Cohort ID to resume
     * @param savepointPath Optional savepoint path to restore from
     * @return CompletableFuture that completes when resume operation finishes
     */
    @Async("jobOperationExecutor")
    public CompletableFuture<Void> resumeJobAsync(String cohortId, String savepointPath) {
        log.info("Starting async resume operation for cohort: {} with savepoint: {}", 
            cohortId, savepointPath != null ? savepointPath : "none");
        long startTime = System.currentTimeMillis();
        
        try {
            // Actual resume operation (includes job submission + wait for RUNNING)
            flinkJobManager.resumeJob(cohortId, savepointPath);
            
            long duration = System.currentTimeMillis() - startTime;
            log.info("Async resume operation completed for cohort: {} in {}ms", cohortId, duration);
            
            // Record success metrics
            meterRegistry.counter("job.operations.resume.success").increment();
            meterRegistry.timer("job.operations.resume.duration")
                .record(duration, java.util.concurrent.TimeUnit.MILLISECONDS);
            
            return CompletableFuture.completedFuture(null);
            
        } catch (Exception e) {
            long duration = System.currentTimeMillis() - startTime;
            log.error("Async resume operation failed for cohort: {} after {}ms", cohortId, duration, e);
            
            // Record failure metrics
            meterRegistry.counter("job.operations.resume.failure",
                "error_type", e.getClass().getSimpleName()
            ).increment();
            
            // Note: FlinkJobManager already sends failure notification via Kafka
            
            // Return failed future with exception
            return CompletableFuture.failedFuture(e);
        }
    }

    /**
     * Deploy a job asynchronously.
     * Note: Currently FlinkJobManager.deployJob() is already handling async deployment,
     * but wrapping it here provides consistent interface and better error handling.
     * 
     * @param cohortId Cohort ID to deploy
     * @return CompletableFuture that completes when deployment is initiated
     */
    @Async("jobOperationExecutor")
    public CompletableFuture<Void> deployJobAsync(String cohortId) {
        log.info("Starting async deploy operation for cohort: {}", cohortId);
        long startTime = System.currentTimeMillis();
        
        try {
            // Actual deploy operation
            flinkJobManager.deployJob(cohortId);
            
            long duration = System.currentTimeMillis() - startTime;
            log.info("Async deploy operation completed for cohort: {} in {}ms", cohortId, duration);
            
            // Record success metrics
            meterRegistry.counter("job.operations.deploy.success").increment();
            meterRegistry.timer("job.operations.deploy.duration")
                .record(duration, java.util.concurrent.TimeUnit.MILLISECONDS);
            
            return CompletableFuture.completedFuture(null);
            
        } catch (Exception e) {
            long duration = System.currentTimeMillis() - startTime;
            log.error("Async deploy operation failed for cohort: {} after {}ms", cohortId, duration, e);
            
            // Record failure metrics
            meterRegistry.counter("job.operations.deploy.failure",
                "error_type", e.getClass().getSimpleName()
            ).increment();
            
            // Return failed future with exception
            return CompletableFuture.failedFuture(e);
        }
    }

    /**
     * Delete/cancel a job asynchronously.
     * 
     * @param cohortId Cohort ID to delete
     * @return CompletableFuture that completes when deletion finishes
     */
    @Async("jobOperationExecutor")
    public CompletableFuture<Void> deleteJobAsync(String cohortId) {
        log.info("Starting async delete operation for cohort: {}", cohortId);
        long startTime = System.currentTimeMillis();
        
        try {
            // Actual delete operation
            flinkJobManager.deleteJob(cohortId);
            
            long duration = System.currentTimeMillis() - startTime;
            log.info("Async delete operation completed for cohort: {} in {}ms", cohortId, duration);
            
            // Record success metrics
            meterRegistry.counter("job.operations.delete.success").increment();
            meterRegistry.timer("job.operations.delete.duration")
                .record(duration, java.util.concurrent.TimeUnit.MILLISECONDS);
            
            return CompletableFuture.completedFuture(null);
            
        } catch (Exception e) {
            long duration = System.currentTimeMillis() - startTime;
            log.error("Async delete operation failed for cohort: {} after {}ms", cohortId, duration, e);
            
            // Record failure metrics
            meterRegistry.counter("job.operations.delete.failure",
                "error_type", e.getClass().getSimpleName()
            ).increment();
            
            // Return failed future with exception
            return CompletableFuture.failedFuture(e);
        }
    }
}

