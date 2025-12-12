package com.cred.cohort.orchestrator.config;

import io.micrometer.core.instrument.MeterRegistry;
import lombok.extern.slf4j.Slf4j;
import org.springframework.aop.interceptor.AsyncUncaughtExceptionHandler;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.AsyncConfigurer;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;

/**
 * Configuration for async job operations with proper thread pool management.
 * 
 * Thread Pool Configuration:
 * - Core pool size: 5 threads (always active)
 * - Max pool size: 20 threads (grows under load)
 * - Queue capacity: 100 (tasks wait in queue before rejection)
 * - Keep alive: 60s (idle threads above core size are terminated)
 * 
 * Protection Mechanisms:
 * - Bounded queue prevents unbounded memory growth
 * - Caller-runs policy provides back-pressure (blocks caller if pool full)
 * - Graceful shutdown on application stop (30s timeout)
 * - Metrics integration for monitoring
 */
@Slf4j
@Configuration
@EnableAsync
public class AsyncConfiguration implements AsyncConfigurer {

    @Value("${cohort.async.core-pool-size:5}")
    private int corePoolSize;

    @Value("${cohort.async.max-pool-size:20}")
    private int maxPoolSize;

    @Value("${cohort.async.queue-capacity:100}")
    private int queueCapacity;

    @Value("${cohort.async.keep-alive-seconds:60}")
    private int keepAliveSeconds;

    @Value("${cohort.async.await-termination-seconds:30}")
    private int awaitTerminationSeconds;

    private final MeterRegistry meterRegistry;

    public AsyncConfiguration(MeterRegistry meterRegistry) {
        this.meterRegistry = meterRegistry;
    }

    /**
     * Executor for async job operations (pause, resume, deploy).
     * Uses caller-runs policy to provide back-pressure when pool is saturated.
     */
    @Bean(name = "jobOperationExecutor")
    public Executor jobOperationExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        
        // Thread pool sizing
        executor.setCorePoolSize(corePoolSize);
        executor.setMaxPoolSize(maxPoolSize);
        executor.setQueueCapacity(queueCapacity);
        executor.setKeepAliveSeconds(keepAliveSeconds);
        
        // Thread naming for easier debugging
        executor.setThreadNamePrefix("job-ops-");
        
        // Allow core threads to timeout when idle
        executor.setAllowCoreThreadTimeOut(false);
        
        // Graceful shutdown
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(awaitTerminationSeconds);
        
        // Rejection policy: CallerRunsPolicy provides back-pressure
        // If pool is full, the calling thread will execute the task
        // This prevents overwhelming the system while maintaining availability
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.CallerRunsPolicy());
        
        // Custom decorator for exception handling and metrics
        executor.setTaskDecorator(runnable -> {
            // Capture context for monitoring
            long startTime = System.nanoTime();
            
            return () -> {
                try {
                    // Increment active tasks metric
                    meterRegistry.counter("job.operations.async.started").increment();
                    
                    // Execute the actual task
                    runnable.run();
                    
                    // Record success
                    meterRegistry.counter("job.operations.async.completed").increment();
                    
                } catch (RejectedExecutionException e) {
                    log.error("Task rejected by executor - pool saturated", e);
                    meterRegistry.counter("job.operations.async.rejected").increment();
                    throw e;
                    
                } catch (Exception e) {
                    log.error("Unhandled exception in async task", e);
                    meterRegistry.counter("job.operations.async.failed").increment();
                    throw e;
                    
                } finally {
                    // Record execution time
                    long duration = System.nanoTime() - startTime;
                    meterRegistry.timer("job.operations.async.duration")
                        .record(duration, java.util.concurrent.TimeUnit.NANOSECONDS);
                }
            };
        });
        
        executor.initialize();
        
        // Register thread pool metrics
        registerThreadPoolMetrics(executor);
        
        log.info("Initialized job operation executor: core={}, max={}, queue={}, keepAlive={}s",
            corePoolSize, maxPoolSize, queueCapacity, keepAliveSeconds);
        
        return executor;
    }

    /**
     * Register thread pool metrics for monitoring.
     */
    private void registerThreadPoolMetrics(ThreadPoolTaskExecutor executor) {
        ThreadPoolExecutor threadPoolExecutor = executor.getThreadPoolExecutor();
        
        // Active threads
        meterRegistry.gauge("job.operations.pool.active", threadPoolExecutor,
            ThreadPoolExecutor::getActiveCount);
        
        // Pool size
        meterRegistry.gauge("job.operations.pool.size", threadPoolExecutor,
            ThreadPoolExecutor::getPoolSize);
        
        // Queue size
        meterRegistry.gauge("job.operations.pool.queue.size", threadPoolExecutor,
            tpe -> tpe.getQueue().size());
        
        // Queue remaining capacity
        meterRegistry.gauge("job.operations.pool.queue.remaining", threadPoolExecutor,
            tpe -> tpe.getQueue().remainingCapacity());
        
        // Completed tasks
        meterRegistry.gauge("job.operations.pool.completed", threadPoolExecutor,
            ThreadPoolExecutor::getCompletedTaskCount);
    }

    /**
     * Configure default async executor for @Async annotations.
     */
    @Override
    public Executor getAsyncExecutor() {
        return jobOperationExecutor();
    }

    /**
     * Global exception handler for uncaught exceptions in async methods.
     */
    @Override
    public AsyncUncaughtExceptionHandler getAsyncUncaughtExceptionHandler() {
        return (throwable, method, params) -> {
            log.error("Uncaught exception in async method: {}.{} with params: {}",
                method.getDeclaringClass().getSimpleName(),
                method.getName(),
                params,
                throwable);
            
            meterRegistry.counter("job.operations.async.uncaught.exception",
                "method", method.getName(),
                "exception", throwable.getClass().getSimpleName()
            ).increment();
            
            // Could also publish to monitoring system or trigger alerts here
        };
    }
}

