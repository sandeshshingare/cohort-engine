package com.cred.cohort.query.config;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthIndicator;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Component;

/**
 * Custom health indicator for Redis connectivity.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RedisHealthIndicator implements HealthIndicator {

    private final RedisTemplate<String, String> redisTemplate;

    @Override
    public Health health() {
        try {
            var connectionFactory = redisTemplate.getConnectionFactory();
            if (connectionFactory == null) {
                return Health.down()
                    .withDetail("redis", "DOWN")
                    .withDetail("error", "Connection factory is null")
                    .build();
            }
            
            String result = connectionFactory.getConnection().ping();
            
            if ("PONG".equals(result)) {
                return Health.up()
                    .withDetail("redis", "UP")
                    .build();
            } else {
                return Health.down()
                    .withDetail("redis", "DOWN")
                    .withDetail("message", "Unexpected ping response: " + result)
                    .build();
            }
        } catch (Exception e) {
            log.warn("Redis health check failed", e);
            return Health.down()
                .withDetail("redis", "DOWN")
                .withDetail("error", e.getMessage())
                .build();
        }
    }
}

