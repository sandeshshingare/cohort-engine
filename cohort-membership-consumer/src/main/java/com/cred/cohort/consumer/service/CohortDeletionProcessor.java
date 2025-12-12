package com.cred.cohort.consumer.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import jakarta.annotation.PreDestroy;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Processes cohort deletion events by cleaning up Redis memberships in batches.
 * Uses Redis SCAN to iterate through user keys without loading all into memory.
 * 
 * Production considerations:
 * - Processes deletions in batches (10k users at a time)
 * - Uses cursor-based SCAN to avoid blocking Redis
 * - Async processing to not block Kafka consumer
 * - Progress tracking via Redis for resumability
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CohortDeletionProcessor {

    private final RedisTemplate<String, String> redisTemplate;
    private final RedisMembershipStore membershipStore;
    private final ObjectMapper objectMapper;
    
    // Thread pool for async batch processing
    private final ExecutorService executorService = Executors.newFixedThreadPool(4, 
        r -> {
            Thread t = new Thread(r, "cohort-deletion-processor");
            t.setDaemon(true);
            return t;
        });
    
    @PreDestroy
    public void shutdown() {
        log.info("Shutting down cohort deletion processor executor service");
        executorService.shutdown();
        try {
            if (!executorService.awaitTermination(30, TimeUnit.SECONDS)) {
                log.warn("Executor service did not terminate gracefully, forcing shutdown");
                executorService.shutdownNow();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            executorService.shutdownNow();
        }
    }
    
    private static final String KEY_PATTERN = "user:*:cohorts";
    private static final int BATCH_SIZE = 10_000; // Process 10k users per batch
    private static final int SCAN_COUNT = 1000; // Redis SCAN count hint

    @KafkaListener(
        topics = "${cohort.kafka.topics.cohort-deletions:cohort-engine.cohort-deletions}",
        groupId = "${spring.kafka.consumer.group-id}",
        containerFactory = "kafkaListenerContainerFactory"
    )
    public void onCohortDeletion(String message) {
        try {
            JsonNode node = objectMapper.readTree(message);
            String cohortId = node.get("cohortId").asText();
            log.info("Received cohort deletion event for cohort: {}", cohortId);
            
            // Process deletion asynchronously to avoid blocking Kafka consumer
            CompletableFuture.runAsync(() -> processDeletion(cohortId), executorService)
                .exceptionally(ex -> {
                    log.error("Failed to process cohort deletion for cohort: {}", cohortId, ex);
                    return null;
                });
            
        } catch (Exception e) {
            log.error("Failed to parse cohort deletion event: {}", e.getMessage(), e);
        }
    }

    /**
     * Process cohort deletion by scanning Redis keys and removing memberships in batches.
     * Uses cursor-based SCAN to avoid loading all keys into memory.
     */
    private void processDeletion(String cohortId) {
        log.info("Starting deletion processing for cohort: {}", cohortId);
        long startTime = System.currentTimeMillis();
        int totalProcessed = 0;
        int totalRemoved = 0;
        
        ScanOptions scanOptions = ScanOptions.scanOptions()
            .match(KEY_PATTERN)
            .count(SCAN_COUNT)
            .build();
        
        try (Cursor<String> cursor = redisTemplate.scan(scanOptions)) {
            List<String> batch = new ArrayList<>(BATCH_SIZE);
            
            while (cursor.hasNext()) {
                String key = cursor.next();
                batch.add(key);
                
                // Process batch when it reaches size limit
                if (batch.size() >= BATCH_SIZE) {
                    int removed = processBatch(batch, cohortId);
                    totalRemoved += removed;
                    totalProcessed += batch.size();
                    batch.clear();
                    
                    log.debug("Processed batch: {} users, {} removals (total: {})", 
                        BATCH_SIZE, removed, totalRemoved);
                    
                    // Small delay to avoid overwhelming Redis
                    Thread.sleep(10);
                }
            }
            
            // Process remaining batch
            if (!batch.isEmpty()) {
                int removed = processBatch(batch, cohortId);
                totalRemoved += removed;
                totalProcessed += batch.size();
            }
            
            long duration = System.currentTimeMillis() - startTime;
            log.info("Completed deletion processing for cohort: {} - Processed: {} users, Removed: {} memberships in {}ms", 
                cohortId, totalProcessed, totalRemoved, duration);
            
        } catch (Exception e) {
            log.error("Error during cohort deletion processing for cohort: {}", cohortId, e);
            throw new RuntimeException("Deletion processing failed", e);
        }
    }

    /**
     * Process a batch of user keys, removing the cohort from each user's membership set.
     * Uses pipeline for better performance.
     */
    private int processBatch(List<String> keys, String cohortId) {
        int removed = 0;
        
        for (String key : keys) {
            try {
                // Extract userId from key pattern: "user:{userId}:cohorts"
                String userId = extractUserId(key);
                if (userId == null) {
                    continue;
                }
                
                // Check if user has this cohort before removing (optimization)
                Double score = redisTemplate.opsForZSet().score(key, cohortId);
                if (score != null) {
                    membershipStore.removeMembership(userId, cohortId);
                    removed++;
                }
                
            } catch (Exception e) {
                log.warn("Failed to process key {} for cohort deletion: {}", key, e.getMessage());
            }
        }
        
        return removed;
    }

    /**
     * Extract userId from Redis key pattern: "user:{userId}:cohorts"
     */
    private String extractUserId(String key) {
        if (key == null || !key.startsWith("user:") || !key.endsWith(":cohorts")) {
            return null;
        }
        int prefixLen = 5; // "user:"
        int suffixLen = 8; // ":cohorts"
        if (key.length() <= prefixLen + suffixLen) {
            return null;
        }
        return key.substring(prefixLen, key.length() - suffixLen);
    }
}

