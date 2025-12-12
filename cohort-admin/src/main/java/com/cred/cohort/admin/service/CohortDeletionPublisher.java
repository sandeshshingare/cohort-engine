package com.cred.cohort.admin.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;

/**
 * Publishes cohort deletion events for async Redis cleanup.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CohortDeletionPublisher {

    private final KafkaTemplate<String, Object> kafkaTemplate;

    @Value("${cohort.kafka.topics.cohort-deletions:cohort-engine.cohort-deletions}")
    private String cohortDeletionsTopic;

    public void publishDeletion(String cohortId) {
        Map<String, Object> event = new HashMap<>();
        event.put("cohortId", cohortId);
        event.put("timestamp", System.currentTimeMillis());
        event.put("action", "DELETE");

        kafkaTemplate.send(cohortDeletionsTopic, cohortId, event)
            .whenComplete((result, ex) -> {
                if (ex != null) {
                    log.error("Failed to publish cohort deletion event for cohort: {}", cohortId, ex);
                } else {
                    log.info("Published cohort deletion event for cohort: {}", cohortId);
                }
            });
    }
}

