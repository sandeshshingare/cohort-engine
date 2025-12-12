package com.cred.cohort.consumer.config;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthIndicator;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

/**
 * Custom health indicator for membership-consumer service.
 * Checks Redis and Kafka connectivity.
 */
@Slf4j
@Component("membershipConsumerHealthIndicator")
@RequiredArgsConstructor
public class MembershipConsumerHealthIndicator implements HealthIndicator {

    private final RedisTemplate<String, String> redisTemplate;
    private final KafkaTemplate<String, Object> kafkaTemplate;

    @Override
    public Health health() {
        Health.Builder builder = new Health.Builder();

        // Check Redis connectivity
        try {
            var connectionFactory = redisTemplate.getConnectionFactory();
            if (connectionFactory == null) {
                builder.down().withDetail("redis", "DOWN").withDetail("redisError", "Connection factory is null");
                return builder.build();
            }
            
            String result = connectionFactory.getConnection().ping();
            
            if ("PONG".equals(result)) {
                builder.withDetail("redis", "UP");
            } else {
                builder.down().withDetail("redis", "DOWN");
                return builder.build();
            }
        } catch (Exception e) {
            log.warn("Redis health check failed", e);
            builder.down().withDetail("redis", "DOWN").withDetail("redisError", e.getMessage());
            return builder.build();
        }

        // Check Kafka connectivity (basic check)
        try {
            // Simple check - get metadata for a topic
            kafkaTemplate.getProducerFactory().createProducer();
            builder.withDetail("kafka", "UP");
        } catch (Exception e) {
            log.warn("Kafka health check failed", e);
            // Return degraded status if Kafka is down but Redis is up
            return Health.status(new org.springframework.boot.actuate.health.Status("DEGRADED", "Kafka unavailable"))
                .withDetail("redis", "UP")
                .withDetail("kafka", "DEGRADED")
                .withDetail("kafkaError", e.getMessage())
                .build();
        }

        return builder.up().build();
    }
}

