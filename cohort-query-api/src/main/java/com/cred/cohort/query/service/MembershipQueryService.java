package com.cred.cohort.query.service;

import com.cred.cohort.common.dto.MembershipResponse;
import com.cred.cohort.query.metrics.QueryMetrics;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ZSetOperations;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class MembershipQueryService {

    private final RedisTemplate<String, String> redisTemplate;
    private final QueryMetrics metrics;

    private static final String KEY_PREFIX = "user:";
    private static final String KEY_SUFFIX = ":cohorts";

    /**
     * Get all active cohorts for a user.
     * Single Redis call using ZRANGEBYSCORE.
     */
    public MembershipResponse getUserCohorts(String userId) {
        long startTime = System.currentTimeMillis();
        
        try {
            if (userId == null || userId.isBlank()) {
                metrics.recordQueryError("invalid_user_id");
                throw new IllegalArgumentException("User ID cannot be null or blank");
            }
            
            String key = buildKey(userId);
            long now = System.currentTimeMillis();

            long redisStart = System.currentTimeMillis();
            Set<ZSetOperations.TypedTuple<String>> results = redisTemplate.opsForZSet()
                .rangeByScoreWithScores(key, now, Double.POSITIVE_INFINITY);
            metrics.recordRedisCommand("ZRANGEBYSCORE", System.currentTimeMillis() - redisStart);

            List<MembershipResponse.CohortMembership> cohorts = new ArrayList<>();
            
            if (results != null) {
                for (ZSetOperations.TypedTuple<String> tuple : results) {
                    if (tuple == null || tuple.getValue() == null) {
                        continue;
                    }
                    
                    String cohortId = tuple.getValue();
                    Double score = tuple.getScore();
                    Long expiresAt = score != null && score < Long.MAX_VALUE ? score.longValue() : null;
                    
                    cohorts.add(MembershipResponse.CohortMembership.builder()
                        .cohortId(cohortId)
                        .expiresAt(expiresAt)
                        .build());
                }
            }

            long duration = System.currentTimeMillis() - startTime;
            metrics.recordUserLookup(cohorts.size(), duration);

            return MembershipResponse.builder()
                .userId(userId)
                .cohorts(cohorts)
                .build();
        } catch (Exception e) {
            metrics.recordQueryError(e.getClass().getSimpleName());
            throw e;
        }
    }

    /**
     * Check if user belongs to a specific cohort.
     */
    public boolean isMember(String userId, String cohortId) {
        if (userId == null || userId.isBlank()) {
            throw new IllegalArgumentException("User ID cannot be null or blank");
        }
        if (cohortId == null || cohortId.isBlank()) {
            throw new IllegalArgumentException("Cohort ID cannot be null or blank");
        }
        
        String key = buildKey(userId);
        long redisStart = System.currentTimeMillis();
        Double score = redisTemplate.opsForZSet().score(key, cohortId);
        metrics.recordRedisCommand("ZSCORE", System.currentTimeMillis() - redisStart);
        
        if (score == null) {
            return false;
        }
        
        return score > System.currentTimeMillis();
    }

    /**
     * Batch check memberships for multiple users.
     * Handles duplicate user IDs by keeping the first occurrence.
     */
    public Map<String, MembershipResponse> batchGetMemberships(List<String> userIds) {
        long startTime = System.currentTimeMillis();
        
        try {
            if (userIds == null || userIds.isEmpty()) {
                return Collections.emptyMap();
            }
            
            if (userIds.size() > 100) {
                metrics.recordQueryError("batch_size_exceeded");
                throw new IllegalArgumentException("Batch size cannot exceed 100 users");
            }
            
            // Use LinkedHashMap to preserve order and handle duplicates by keeping first occurrence
            Map<String, MembershipResponse> result = userIds.stream()
                .filter(userId -> userId != null && !userId.isBlank())
                .distinct()
                .collect(Collectors.toMap(
                    userId -> userId,
                    this::getUserCohorts,
                    (existing, replacement) -> existing, // Keep first occurrence on duplicate
                    java.util.LinkedHashMap::new
                ));
            
            long duration = System.currentTimeMillis() - startTime;
            metrics.recordBatchQuery(result.size(), duration);
            
            return result;
        } catch (Exception e) {
            metrics.recordQueryError(e.getClass().getSimpleName());
            throw e;
        }
    }

    /**
     * Check multiple users against a specific cohort.
     * Handles duplicate user IDs by keeping the first occurrence.
     */
    public Map<String, Boolean> batchCheckCohort(String cohortId, List<String> userIds) {
        if (cohortId == null || cohortId.isBlank()) {
            throw new IllegalArgumentException("Cohort ID cannot be null or blank");
        }
        if (userIds == null || userIds.isEmpty()) {
            return Collections.emptyMap();
        }
        
        if (userIds.size() > 100) {
            throw new IllegalArgumentException("Batch size cannot exceed 100 users");
        }
        
        // Use LinkedHashMap to preserve order and handle duplicates by keeping first occurrence
        Map<String, Boolean> results = new java.util.LinkedHashMap<>();
        java.util.Set<String> processed = new java.util.HashSet<>();
        long now = System.currentTimeMillis();

        for (String userId : userIds) {
            if (userId == null || userId.isBlank()) {
                continue;
            }
            
            // Skip if already processed (duplicate)
            if (processed.contains(userId)) {
                continue;
            }
            
            processed.add(userId);
            String key = buildKey(userId);
            long redisStart = System.currentTimeMillis();
            Double score = redisTemplate.opsForZSet().score(key, cohortId);
            metrics.recordRedisCommand("ZSCORE", System.currentTimeMillis() - redisStart);
            results.put(userId, score != null && score > now);
        }

        return results;
    }

    /**
     * Get all members of a specific cohort.
     * Scans Redis keys to find all users who have this cohort in their membership set.
     * Note: This is an expensive operation as it scans all user keys.
     */
    public List<CohortMemberResponse> getCohortMembers(String cohortId) {
        if (cohortId == null || cohortId.isBlank()) {
            throw new IllegalArgumentException("Cohort ID cannot be null or blank");
        }
        
        List<CohortMemberResponse> members = new ArrayList<>();
        long now = System.currentTimeMillis();
        
        // Scan all Redis keys matching user:*:cohorts pattern
        long redisStart = System.currentTimeMillis();
        Set<String> keys = redisTemplate.keys(KEY_PREFIX + "*" + KEY_SUFFIX);
        metrics.recordRedisCommand("KEYS", System.currentTimeMillis() - redisStart);
        
        if (keys != null) {
            for (String key : keys) {
                // Extract userId from key (user:{userId}:cohorts)
                String userId = extractUserIdFromKey(key);
                if (userId == null) {
                    continue;
                }
                
                // Check if this user has the cohortId in their set with valid expiry
                long scoreStart = System.currentTimeMillis();
                Double score = redisTemplate.opsForZSet().score(key, cohortId);
                metrics.recordRedisCommand("ZSCORE", System.currentTimeMillis() - scoreStart);
                if (score != null && score > now) {
                    Long expiresAt = score < Long.MAX_VALUE ? score.longValue() : null;
                    members.add(CohortMemberResponse.builder()
                        .userId(userId)
                        .expiresAt(expiresAt)
                        .build());
                }
            }
        }
        
        return members;
    }

    private String extractUserIdFromKey(String key) {
        // Key format: user:{userId}:cohorts
        if (key == null || !key.startsWith(KEY_PREFIX) || !key.endsWith(KEY_SUFFIX)) {
            return null;
        }
        String userId = key.substring(KEY_PREFIX.length(), key.length() - KEY_SUFFIX.length());
        return userId.isEmpty() ? null : userId;
    }

    private String buildKey(String userId) {
        return KEY_PREFIX + userId + KEY_SUFFIX;
    }
    
    /**
     * Response DTO for cohort member listing.
     */
    @lombok.Data
    @lombok.Builder
    public static class CohortMemberResponse {
        private String userId;
        private Long expiresAt;
    }
}

