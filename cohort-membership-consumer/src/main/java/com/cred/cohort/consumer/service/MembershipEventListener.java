package com.cred.cohort.consumer.service;

import com.cred.cohort.consumer.metrics.ConsumerMetrics;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.stereotype.Component;

import java.util.List;

@Slf4j
@Component
@RequiredArgsConstructor
public class MembershipEventListener {

    private final RedisMembershipStore membershipStore;
    private final ObjectMapper objectMapper;
    private final ConsumerMetrics metrics;

    @KafkaListener(
        topics = "${cohort.kafka.topics.membership-changes}",
        groupId = "${spring.kafka.consumer.group-id}",
        containerFactory = "batchKafkaListenerContainerFactory"
    )
    public void onMembershipEvents(
            @Payload List<String> messages,
            @Header(KafkaHeaders.RECEIVED_PARTITION) List<Integer> partitions,
            @Header(KafkaHeaders.OFFSET) List<Long> offsets) {
        
        long startTime = System.currentTimeMillis();
        log.debug("Received {} membership events", messages.size());

        int successCount = 0;
        for (int i = 0; i < messages.size(); i++) {
            String message = messages.get(i);
            try {
                processMembershipEvent(message);
                successCount++;
            } catch (Exception e) {
                log.error("Failed to process membership event: partition={}, offset={}, error={}",
                    partitions.get(i), offsets.get(i), e.getMessage());
                metrics.recordProcessingError("processing_exception");
            }
        }
        
        long duration = System.currentTimeMillis() - startTime;
        metrics.recordBatchProcessed(successCount, duration);
    }

    private void processMembershipEvent(String json) {
        if (json == null || json.isBlank()) {
            log.warn("Received null or blank membership event");
            metrics.recordProcessingError("empty_event");
            return;
        }
        
        try {
            JsonNode node = objectMapper.readTree(json);
            
            if (!node.has("user_id") || !node.has("cohort_id") || !node.has("event_timestamp")) {
                log.warn("Missing required fields in membership event: {}", json);
                metrics.recordProcessingError("missing_fields");
                return;
            }
            
            String userId = node.get("user_id").asText();
            String cohortId = node.get("cohort_id").asText();
            long eventTimestamp = node.get("event_timestamp").asLong();
            int ttlSeconds = node.has("ttl_seconds") ? node.get("ttl_seconds").asInt() : -1;

            if (userId == null || userId.isBlank() || cohortId == null || cohortId.isBlank()) {
                log.warn("Invalid userId or cohortId in membership event: userId={}, cohortId={}", userId, cohortId);
                metrics.recordProcessingError("invalid_ids");
                return;
            }

            long expiryTimestamp;
            if (ttlSeconds > 0) {
                expiryTimestamp = eventTimestamp + (ttlSeconds * 1000L);
            } else {
                expiryTimestamp = Long.MAX_VALUE; // Permanent
            }

            log.debug("Processing membership: userId={}, cohortId={}, ttl={}, expiry={}",
                userId, cohortId, ttlSeconds, expiryTimestamp);

            // Write to Redis with timing
            long writeStart = System.currentTimeMillis();
            try {
            membershipStore.addMembership(userId, cohortId, expiryTimestamp);
                long writeDuration = System.currentTimeMillis() - writeStart;
                metrics.recordMembershipUpdate(cohortId, writeDuration);
            } catch (Exception e) {
                metrics.recordRedisWriteError();
                throw e;
            }
            
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            log.error("Failed to parse membership event JSON: {}", e.getMessage());
            metrics.recordProcessingError("json_parse_error");
            // Don't throw - allow processing to continue with other events
        } catch (Exception e) {
            log.error("Failed to process membership event: {}", e.getMessage(), e);
            metrics.recordProcessingError("unknown_error");
            // Don't throw - allow processing to continue with other events
        }
    }
}
