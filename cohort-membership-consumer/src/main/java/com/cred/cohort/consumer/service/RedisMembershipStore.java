package com.cred.cohort.consumer.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Redis-backed membership store using ZSET.
 * Key: user:{userId}:cohorts
 * Score: expiry timestamp (or Long.MAX_VALUE for permanent)
 * Member: cohortId
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RedisMembershipStore {

    private final RedisTemplate<String, String> redisTemplate;

    private static final String KEY_PREFIX = "user:";
    private static final String KEY_SUFFIX = ":cohorts";

    /**
     * Add or update membership with expiry score.
     * ZADD is idempotent - updates score if member exists.
     */
    public void addMembership(String userId, String cohortId, long expiryTimestamp) {
        String key = buildKey(userId);
        redisTemplate.opsForZSet().add(key, cohortId, expiryTimestamp);
        log.trace("Added membership: key={}, cohortId={}, expiry={}", key, cohortId, expiryTimestamp);
    }

    /**
     * Remove specific membership.
     */
    public void removeMembership(String userId, String cohortId) {
        String key = buildKey(userId);
        redisTemplate.opsForZSet().remove(key, cohortId);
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
     */
    public void cleanupExpired(String userId) {
        String key = buildKey(userId);
        long now = System.currentTimeMillis();
        redisTemplate.opsForZSet().removeRangeByScore(key, 0, now);
    }

    /**
     * Remove all memberships for a cohort (used during cohort deletion).
     */
    public void removeCohortMemberships(String cohortId, Set<String> userIds) {
        for (String userId : userIds) {
            removeMembership(userId, cohortId);
        }
        log.info("Removed {} memberships for cohort: {}", userIds.size(), cohortId);
    }

    private String buildKey(String userId) {
        return KEY_PREFIX + userId + KEY_SUFFIX;
    }
}

