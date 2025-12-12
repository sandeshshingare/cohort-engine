package com.cred.cohort.orchestrator.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;

/**
 * Notifies cohort-admin about job status changes.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class JobStatusNotifier {

    private final KafkaTemplate<String, Object> kafkaTemplate;

    @Value("${cohort.kafka.topics.job-status:cohort-engine.job-status}")
    private String jobStatusTopic;

    public void notifyStatus(String cohortId, String status) {
        notifyStatus(cohortId, status, null, null, null);
    }

    public void notifyStatus(String cohortId, String status, String flinkJobId, String savepointPath) {
        notifyStatus(cohortId, status, flinkJobId, savepointPath, null);
    }

    public void notifyStatus(String cohortId, String status, String flinkJobId, String savepointPath, String errorMessage) {
        Map<String, Object> event = new HashMap<>();
        event.put("cohortId", cohortId);
        event.put("status", status);
        event.put("timestamp", System.currentTimeMillis());
        
        if (flinkJobId != null) {
            event.put("flinkJobId", flinkJobId);
        }
        if (savepointPath != null) {
            event.put("savepointPath", savepointPath);
        }
        if (errorMessage != null) {
            event.put("errorMessage", errorMessage);
        }

        kafkaTemplate.send(jobStatusTopic, cohortId, event)
            .whenComplete((result, ex) -> {
                if (ex != null) {
                    log.error("Failed to send status notification for cohort: {}", cohortId, ex);
                } else {
                    log.debug("Status notification sent: {} for cohort: {} (savepoint: {}, error: {})", 
                        status, cohortId, savepointPath, errorMessage != null ? "yes" : "no");
                }
            });
    }
}

