package com.cred.cohort.consumer.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ZSetOperations;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Collections;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/**
 * Redis-backed membership store using ZSET.
 * Key: user:{userId}:cohorts
 * Score: expiry timestamp (or Long.MAX_VALUE for permanent)
 * Member: cohortId
 * 
 * Key Expiration Strategy:
 * - Each key has TTL set to max(member expiry times) + 1 day buffer
 * - This prevents memory leak from accumulating user keys
 * - Keys with only permanent memberships (Long.MAX_VALUE) don't expire
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RedisMembershipStore {

    private final RedisTemplate<String, String> redisTemplate;

    private static final String KEY_PREFIX = "user:";
    private static final String KEY_SUFFIX = ":cohorts";
    private static final long EXPIRY_BUFFER_SECONDS = 86400; // 1 day buffer after last membership expires

    /**
     * Add or update membership with expiry score.
     * ZADD is idempotent - updates score if member exists.
     * 
     * Also sets/updates key TTL to prevent memory leak.
     */
    public void addMembership(String userId, String cohortId, long expiryTimestamp) {
        String key = buildKey(userId);
        redisTemplate.opsForZSet().add(key, cohortId, expiryTimestamp);
        
        // Update key TTL based on max expiry in the ZSET
        updateKeyExpiry(key);
        
        log.trace("Added membership: key={}, cohortId={}, expiry={}", key, cohortId, expiryTimestamp);
    }
    
    /**
     * Update Redis key TTL based on the maximum expiry timestamp in the ZSET.
     * This prevents memory leak by ensuring keys expire after all memberships expire.
     */
    private void updateKeyExpiry(String key) {
        try {
            // Get the member with highest score (latest expiry)
            Set<ZSetOperations.TypedTuple<String>> maxSet = 
                redisTemplate.opsForZSet().reverseRangeWithScores(key, 0, 0);
            
            if (maxSet != null && !maxSet.isEmpty()) {
                ZSetOperations.TypedTuple<String> maxEntry = maxSet.iterator().next();
                Double maxScore = maxEntry.getScore();
                
                if (maxScore != null && maxScore < Long.MAX_VALUE) {
                    // Calculate TTL: time until max expiry + buffer
                    long now = System.currentTimeMillis();
                    long ttlSeconds = ((maxScore.longValue() - now) / 1000) + EXPIRY_BUFFER_SECONDS;
                    
                    if (ttlSeconds > 0) {
                        redisTemplate.expire(key, ttlSeconds, TimeUnit.SECONDS);
                        log.trace("Set key TTL: key={}, ttl={}s", key, ttlSeconds);
                    } else {
                        // All memberships already expired, set short TTL for cleanup
                        redisTemplate.expire(key, EXPIRY_BUFFER_SECONDS, TimeUnit.SECONDS);
                        log.trace("Set cleanup TTL: key={}, ttl={}s", key, EXPIRY_BUFFER_SECONDS);
                    }
                }
                // If maxScore == Long.MAX_VALUE (permanent), don't set TTL
            }
        } catch (Exception e) {
            // Don't fail the operation if TTL update fails
            log.warn("Failed to update key expiry for key: {}", key, e);
        }
    }

    /**
     * Remove specific membership.
     * Updates key TTL after removal.
     */
    public void removeMembership(String userId, String cohortId) {
        String key = buildKey(userId);
        Long removed = redisTemplate.opsForZSet().remove(key, cohortId);
        
        if (removed != null && removed > 0) {
            // Check if key is now empty
            Long size = redisTemplate.opsForZSet().size(key);
            if (size != null && size == 0) {
                // Delete empty key immediately
                redisTemplate.delete(key);
                log.trace("Deleted empty key: {}", key);
            } else {
                // Update TTL based on remaining memberships
                updateKeyExpiry(key);
            }
        }
        
        log.trace("Removed membership: key={}, cohortId={}", key, cohortId);
    }

    /**
     * Get all active (non-expired) cohorts for a user.
     */
    public Set<String> getActiveCohorts(String userId) {
        String key = buildKey(userId);
        long now = System.currentTimeMillis();
        
        // Get all members with score > now (not expired)
        Set<String> cohorts = redisTemplate.opsForZSet()
            .rangeByScore(key, now, Double.POSITIVE_INFINITY);
        
        return cohorts != null ? cohorts : Collections.emptySet();
    }

    /**
     * Check if user is member of specific cohort.
     */
    public boolean isMember(String userId, String cohortId) {
        String key = buildKey(userId);
        Double score = redisTemplate.opsForZSet().score(key, cohortId);
        
        if (score == null) {
            return false;
        }
        
        return score > System.currentTimeMillis();
    }

    /**
     * Get membership with expiry info.
     */
    public Long getMembershipExpiry(String userId, String cohortId) {
        String key = buildKey(userId);
        Double score = redisTemplate.opsForZSet().score(key, cohortId);
        return score != null ? score.longValue() : null;
    }

    /**
     * Remove all expired memberships for a user.
     * Updates key TTL or deletes key if empty.
     */
    public void cleanupExpired(String userId) {
        String key = buildKey(userId);
        long now = System.currentTimeMillis();
        Long removed = redisTemplate.opsForZSet().removeRangeByScore(key, 0, now);
        
        if (removed != null && removed > 0) {
            log.debug("Cleaned up {} expired memberships for user: {}", removed, userId);
            
            // Check if key is now empty
            Long size = redisTemplate.opsForZSet().size(key);
            if (size != null && size == 0) {
                redisTemplate.delete(key);
                log.trace("Deleted empty key after cleanup: {}", key);
            } else {
                // Update TTL based on remaining memberships
                updateKeyExpiry(key);
            }
        }
    }

    /**
     * Remove all memberships for a cohort (used during cohort deletion).
     * Uses Redis pipeline for better performance.
     */
    public void removeCohortMemberships(String cohortId, Set<String> userIds) {
        if (userIds.isEmpty()) {
            return;
        }
        
        // Use pipeline for bulk operations
        redisTemplate.executePipelined((org.springframework.data.redis.core.RedisCallback<Object>) connection -> {
            for (String userId : userIds) {
                String key = buildKey(userId);
                byte[] keyBytes = key.getBytes(java.nio.charset.StandardCharsets.UTF_8);
                byte[] cohortBytes = cohortId.getBytes(java.nio.charset.StandardCharsets.UTF_8);
                connection.zSetCommands().zRem(keyBytes, cohortBytes);
            }
            return null;
        });
        
        // Update TTL for affected keys (not in pipeline to keep it simple)
        for (String userId : userIds) {
            String key = buildKey(userId);
            Long size = redisTemplate.opsForZSet().size(key);
            if (size != null && size == 0) {
                redisTemplate.delete(key);
            } else if (size != null && size > 0) {
                updateKeyExpiry(key);
            }
        }
        
        log.info("Removed {} memberships for cohort: {}", userIds.size(), cohortId);
    }

    private String buildKey(String userId) {
        return KEY_PREFIX + userId + KEY_SUFFIX;
    }
}

