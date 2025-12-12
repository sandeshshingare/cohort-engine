package com.cred.cohort.admin.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.aop.interceptor.AsyncUncaughtExceptionHandler;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.AsyncConfigurer;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.Executor;
import java.util.concurrent.ThreadPoolExecutor;

/**
 * Async configuration for cohort operations.
 * Enables async event handling for job deployment after cohort creation.
 */
@Slf4j
@Configuration
@EnableAsync
@EnableScheduling
public class AsyncConfiguration implements AsyncConfigurer {

    @Value("${cohort.async.core-pool-size:2}")
    private int corePoolSize;

    @Value("${cohort.async.max-pool-size:10}")
    private int maxPoolSize;

    @Value("${cohort.async.queue-capacity:50}")
    private int queueCapacity;

    /**
     * Executor for async cohort deployment operations.
     */
    @Bean(name = "cohortDeploymentExecutor")
    public Executor cohortDeploymentExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(corePoolSize);
        executor.setMaxPoolSize(maxPoolSize);
        executor.setQueueCapacity(queueCapacity);
        executor.setThreadNamePrefix("cohort-deploy-");
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(30);
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.CallerRunsPolicy());
        executor.initialize();
        
        log.info("Initialized cohort deployment executor: core={}, max={}, queue={}",
            corePoolSize, maxPoolSize, queueCapacity);
        
        return executor;
    }

    @Override
    public Executor getAsyncExecutor() {
        return cohortDeploymentExecutor();
    }

    @Override
    public AsyncUncaughtExceptionHandler getAsyncUncaughtExceptionHandler() {
        return (throwable, method, params) -> 
            log.error("Uncaught exception in async method: {}.{}", 
                method.getDeclaringClass().getSimpleName(), 
                method.getName(), 
                throwable);
    }
}

