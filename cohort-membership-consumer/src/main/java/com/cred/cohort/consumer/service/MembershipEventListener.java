package com.cred.cohort.consumer.service;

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

    @KafkaListener(
        topics = "${cohort.kafka.topics.membership-changes}",
        groupId = "${spring.kafka.consumer.group-id}",
        containerFactory = "batchKafkaListenerContainerFactory"
    )
    public void onMembershipEvents(
            @Payload List<String> messages,
            @Header(KafkaHeaders.RECEIVED_PARTITION) List<Integer> partitions,
            @Header(KafkaHeaders.OFFSET) List<Long> offsets) {
        
        log.debug("Received {} membership events", messages.size());

        for (int i = 0; i < messages.size(); i++) {
            String message = messages.get(i);
            try {
                processMembershipEvent(message);
            } catch (Exception e) {
                log.error("Failed to process membership event: partition={}, offset={}, error={}",
                    partitions.get(i), offsets.get(i), e.getMessage());
            }
        }
    }

    private void processMembershipEvent(String json) {
        if (json == null || json.isBlank()) {
            log.warn("Received null or blank membership event");
            return;
        }
        
        try {
            JsonNode node = objectMapper.readTree(json);
            
            if (!node.has("user_id") || !node.has("cohort_id") || !node.has("event_timestamp")) {
                log.warn("Missing required fields in membership event: {}", json);
                return;
            }
            
            String userId = node.get("user_id").asText();
            String cohortId = node.get("cohort_id").asText();
            long eventTimestamp = node.get("event_timestamp").asLong();
            int ttlSeconds = node.has("ttl_seconds") ? node.get("ttl_seconds").asInt() : -1;

            if (userId == null || userId.isBlank() || cohortId == null || cohortId.isBlank()) {
                log.warn("Invalid userId or cohortId in membership event: userId={}, cohortId={}", userId, cohortId);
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

            membershipStore.addMembership(userId, cohortId, expiryTimestamp);
            
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            log.error("Failed to parse membership event JSON: {}", e.getMessage());
            // Don't throw - allow processing to continue with other events
        } catch (Exception e) {
            log.error("Failed to process membership event: {}", e.getMessage(), e);
            // Don't throw - allow processing to continue with other events
        }
    }
}
