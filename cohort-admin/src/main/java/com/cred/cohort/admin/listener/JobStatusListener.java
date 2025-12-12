package com.cred.cohort.admin.listener;

import com.cred.cohort.admin.service.CohortService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * Listens for job status updates from the orchestrator.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class JobStatusListener {

    private final CohortService cohortService;
    private final ObjectMapper objectMapper;

    @KafkaListener(
            topics = "${cohort.kafka.topics.job-status:cohort-engine.job-status}",
            groupId = "cohort-admin-status"
    )
    public void onJobStatus(String message) {
        try {
            JsonNode node = objectMapper.readTree(message);
            
            String cohortIdStr = node.get("cohortId").asText();
            String status = node.get("status").asText();
            
            // Extract optional fields
            String flinkJobId = node.has("flinkJobId") ? node.get("flinkJobId").asText() : null;
            String savepointPath = node.has("savepointPath") ? node.get("savepointPath").asText() : null;
            String errorMessage = node.has("errorMessage") ? node.get("errorMessage").asText() : null;
            
            UUID cohortId = UUID.fromString(cohortIdStr);
            
            log.info("Received job status update: cohortId={}, status={}, flinkJobId={}, savepointPath={}, error={}", 
                cohortId, status, flinkJobId, savepointPath, errorMessage != null ? "yes" : "no");
            
            cohortService.handleJobStatusUpdate(cohortId, status, flinkJobId, savepointPath, errorMessage);
            
        } catch (Exception e) {
            log.error("Failed to process job status message: {}", message, e);
        }
    }
}

