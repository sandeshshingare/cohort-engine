package com.cred.cohort.admin.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Client for Job Orchestrator service.
 * Uses REST API for synchronous job management.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class JobOrchestratorClient {

    private final RestTemplate restTemplate;

    @Value("${cohort.job-orchestrator.url:http://cohort-job-orchestrator:8084}")
    private String orchestratorUrl;

    public void deployJob(UUID cohortId) {
        String url = orchestratorUrl + "/api/v1/jobs/" + cohortId + "/deploy";
        log.info("Requesting job deployment for cohort: {}", cohortId);

        int maxRetries = 3;
        long retryDelayMs = 1000;
        
        for (int attempt = 1; attempt <= maxRetries; attempt++) {
            try {
                @SuppressWarnings("unchecked")
                ResponseEntity<Map<String, Object>> response = (ResponseEntity<Map<String, Object>>) (ResponseEntity<?>) restTemplate.postForEntity(url, null, Map.class);
                
                if (response.getStatusCode().is2xxSuccessful()) {
                    log.info("Job deployment initiated for cohort: {}", cohortId);
                    return;
                } else {
                    log.warn("Job deployment failed for cohort: {}, status: {} (attempt {}/{})", 
                        cohortId, response.getStatusCode(), attempt, maxRetries);
                    
                    if (attempt < maxRetries) {
                        Thread.sleep(retryDelayMs * attempt);
                        continue;
                    }
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                log.error("Interrupted while deploying job for cohort: {}", cohortId);
                throw new RuntimeException("Interrupted while deploying job", e);
            } catch (Exception e) {
                log.warn("Failed to deploy job for cohort: {} (attempt {}/{}): {}", 
                    cohortId, attempt, maxRetries, e.getMessage());
                
                if (attempt < maxRetries) {
                    try {
                        Thread.sleep(retryDelayMs * attempt);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        log.error("Interrupted during retry for cohort: {}", cohortId);
                        throw new RuntimeException("Interrupted during retry", ie);
                    }
                } else {
                    log.error("Failed to deploy job for cohort: {} after {} attempts", cohortId, maxRetries, e);
                    throw new RuntimeException("Failed to deploy job after " + maxRetries + " attempts: " + e.getMessage(), e);
                }
            }
        }
    }

    /**
     * Deploy job and wait for it to complete (RUNNING or FAILED).
     * @param cohortId Cohort ID
     * @param timeoutSeconds Maximum time to wait in seconds
     * @throws RuntimeException if deployment fails or times out
     */
    public void deployJobAndWait(UUID cohortId, int timeoutSeconds) {
        log.info("Deploying job for cohort: {} and waiting for completion (timeout: {}s)", cohortId, timeoutSeconds);
        
        // Initiate deployment
        deployJob(cohortId);
        
        // Poll for job status until RUNNING or FAILED
        long startTime = System.currentTimeMillis();
        long timeoutMs = timeoutSeconds * 1000L;
        long pollIntervalMs = 2000; // Poll every 2 seconds
        
        while (System.currentTimeMillis() - startTime < timeoutMs) {
            try {
                Map<String, Object> jobStatus = getJobStatus(cohortId);
                if (jobStatus != null) {
                    Object statusObj = jobStatus.get("status");
                    String status = statusObj != null ? statusObj.toString() : null;
                    
                    if ("RUNNING".equals(status)) {
                        log.info("Job deployment completed successfully for cohort: {}", cohortId);
                        return;
                    } else if ("FAILED".equals(status)) {
                        Object errorObj = jobStatus.get("errorMessage");
                        String errorMessage = errorObj != null ? errorObj.toString() : "Unknown error";
                        throw new RuntimeException("Job deployment failed: " + errorMessage);
                    } else if ("DEPLOYING".equals(status) || "PENDING".equals(status)) {
                        // Still deploying, continue polling
                        log.debug("Job still deploying for cohort: {} (status: {}), waiting...", cohortId, status);
                    }
                } else {
                    // Job status not found yet, might still be initializing
                    log.debug("Job status not available yet for cohort: {}, waiting...", cohortId);
                }
                
                Thread.sleep(pollIntervalMs);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new RuntimeException("Interrupted while waiting for job deployment", e);
            } catch (RuntimeException e) {
                // Re-throw deployment failures
                throw e;
            } catch (Exception e) {
                log.warn("Error polling job status for cohort: {}, continuing...", cohortId, e);
                try {
                    Thread.sleep(pollIntervalMs);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    throw new RuntimeException("Interrupted while polling job status", ie);
                }
            }
        }
        
        // Timeout reached - check final status
        Map<String, Object> finalStatus = getJobStatus(cohortId);
        if (finalStatus != null) {
            Object statusObj = finalStatus.get("status");
            String status = statusObj != null ? statusObj.toString() : null;
            if ("FAILED".equals(status)) {
                Object errorObj = finalStatus.get("errorMessage");
                String errorMessage = errorObj != null ? errorObj.toString() : "Unknown error";
                throw new RuntimeException("Job deployment failed: " + errorMessage);
            }
        }
        
        throw new RuntimeException("Job deployment timed out after " + timeoutSeconds + " seconds");
    }

    /**
     * Initiate async pause operation - returns immediately.
     * Status updates will be sent via Kafka by the orchestrator.
     */
    public void pauseJob(UUID cohortId) {
        String url = orchestratorUrl + "/api/v1/jobs/" + cohortId + "/pause";
        log.info("Initiating async job pause for cohort: {}", cohortId);

        int maxRetries = 3;
        long retryDelayMs = 1000;
        
        // Initiate pause (async operation)
        for (int attempt = 1; attempt <= maxRetries; attempt++) {
            try {
                ResponseEntity<Void> response = restTemplate.postForEntity(url, null, Void.class);
                
                if (response.getStatusCode().is2xxSuccessful()) {
                    log.info("Job pause initiated successfully for cohort: {}", cohortId);
                    return; // Return immediately - status updates will come via Kafka
                } else {
                    log.warn("Job pause initiation failed for cohort: {}, status: {} (attempt {}/{})", 
                        cohortId, response.getStatusCode(), attempt, maxRetries);
                    
                    if (attempt < maxRetries) {
                        Thread.sleep(retryDelayMs * attempt);
                        continue;
                    } else {
                        throw new RuntimeException("Failed to initiate pause after " + maxRetries + " attempts");
                    }
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                log.error("Interrupted while initiating pause for cohort: {}", cohortId);
                throw new RuntimeException("Interrupted while initiating pause", e);
            } catch (Exception e) {
                log.warn("Failed to initiate pause for cohort: {} (attempt {}/{}): {}", 
                    cohortId, attempt, maxRetries, e.getMessage());
                
                if (attempt < maxRetries) {
                    try {
                        Thread.sleep(retryDelayMs * attempt);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        throw new RuntimeException("Interrupted during retry", ie);
                    }
                } else {
                    log.error("Failed to initiate pause for cohort: {} after {} attempts", cohortId, maxRetries, e);
                    throw new RuntimeException("Failed to initiate pause after " + maxRetries + " attempts", e);
                }
            }
        }
    }

    public void pauseJobAndWait(UUID cohortId, int timeoutSeconds) {
        String url = orchestratorUrl + "/api/v1/jobs/" + cohortId + "/pause";
        log.info("Requesting job pause for cohort: {} and waiting for completion (timeout: {}s)", cohortId, timeoutSeconds);

        int maxRetries = 3;
        long retryDelayMs = 1000;
        
        // Initiate pause
        for (int attempt = 1; attempt <= maxRetries; attempt++) {
            try {
                ResponseEntity<Void> response = restTemplate.postForEntity(url, null, Void.class);
                
                if (response.getStatusCode().is2xxSuccessful()) {
                    log.info("Job pause initiated for cohort: {}", cohortId);
                    break;
                } else {
                    log.warn("Job pause failed for cohort: {}, status: {} (attempt {}/{})", 
                        cohortId, response.getStatusCode(), attempt, maxRetries);
                    
                    if (attempt < maxRetries) {
                        Thread.sleep(retryDelayMs * attempt);
                        continue;
                    } else {
                        throw new RuntimeException("Failed to initiate pause after " + maxRetries + " attempts");
                    }
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                log.error("Interrupted while pausing job for cohort: {}", cohortId);
                throw new RuntimeException("Interrupted while pausing job", e);
            } catch (Exception e) {
                log.warn("Failed to pause job for cohort: {} (attempt {}/{}): {}", 
                    cohortId, attempt, maxRetries, e.getMessage());
                
                if (attempt < maxRetries) {
                    try {
                        Thread.sleep(retryDelayMs * attempt);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        throw new RuntimeException("Interrupted during retry", ie);
                    }
                } else {
                    log.error("Failed to pause job for cohort: {} after {} attempts", cohortId, maxRetries, e);
                    throw new RuntimeException("Failed to pause job after " + maxRetries + " attempts", e);
                }
            }
        }

        // Poll for job status until PAUSED or FAILED
        long startTime = System.currentTimeMillis();
        long timeoutMs = timeoutSeconds * 1000L;
        long pollIntervalMs = 2000; // Poll every 2 seconds
        
        while (System.currentTimeMillis() - startTime < timeoutMs) {
            try {
                Map<String, Object> jobStatus = getJobStatus(cohortId);
                if (jobStatus != null) {
                    Object statusObj = jobStatus.get("status");
                    String status = statusObj != null ? statusObj.toString() : null;
                    
                    if ("PAUSED".equals(status)) {
                        log.info("Job pause completed successfully for cohort: {}", cohortId);
                        return;
                    } else if ("FAILED".equals(status)) {
                        Object errorObj = jobStatus.get("errorMessage");
                        String errorMessage = errorObj != null ? errorObj.toString() : "Unknown error";
                        throw new RuntimeException("Job pause failed: " + errorMessage);
                    } else if ("RUNNING".equals(status)) {
                        // Still running, continue polling
                        log.debug("Job still running for cohort: {} (status: {}), waiting...", cohortId, status);
                    } else if ("DEPLOYING".equals(status) || "PENDING".equals(status)) {
                        // Transitional state, continue polling
                        log.debug("Job in transitional state for cohort: {} (status: {}), waiting...", cohortId, status);
                    }
                } else {
                    // Job status not found yet, might still be processing
                    log.debug("Job status not available yet for cohort: {}, waiting...", cohortId);
                }
                
                Thread.sleep(pollIntervalMs);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new RuntimeException("Interrupted while waiting for job pause", e);
            } catch (RuntimeException e) {
                // Re-throw pause failures
                throw e;
            } catch (Exception e) {
                log.warn("Error polling job status for cohort: {}, continuing...", cohortId, e);
                try {
                    Thread.sleep(pollIntervalMs);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    throw new RuntimeException("Interrupted while polling job status", ie);
                }
            }
        }
        
        // Timeout reached - check final status
        Map<String, Object> finalStatus = getJobStatus(cohortId);
        if (finalStatus != null) {
            Object statusObj = finalStatus.get("status");
            String status = statusObj != null ? statusObj.toString() : null;
            if ("FAILED".equals(status)) {
                Object errorObj = finalStatus.get("errorMessage");
                String errorMessage = errorObj != null ? errorObj.toString() : "Unknown error";
                throw new RuntimeException("Job pause failed: " + errorMessage);
            }
            if ("PAUSED".equals(status)) {
                log.info("Job pause completed successfully for cohort: {} (after timeout check)", cohortId);
                return;
            }
        }
        
        throw new RuntimeException("Job pause timed out after " + timeoutSeconds + " seconds. Job may still be running.");
    }

    /**
     * Initiate async resume operation - returns immediately.
     * Status updates will be sent via Kafka by the orchestrator.
     */
    public void resumeJob(UUID cohortId) {
        resumeJob(cohortId, null);
    }

    /**
     * Initiate async resume operation - returns immediately.
     * Status updates will be sent via Kafka by the orchestrator.
     */
    public void resumeJob(UUID cohortId, String savepointPath) {
        String url = orchestratorUrl + "/api/v1/jobs/" + cohortId + "/resume";
        log.info("Initiating async job resume for cohort: {} (savepoint: {})", cohortId, savepointPath != null ? savepointPath : "none");

        int maxRetries = 3;
        long retryDelayMs = 1000;
        
        // Prepare request body with savepoint path if provided
        Map<String, String> requestBody = new HashMap<>();
        if (savepointPath != null && !savepointPath.isEmpty()) {
            requestBody.put("savepointPath", savepointPath);
        }
        
        // Initiate resume (async operation)
        for (int attempt = 1; attempt <= maxRetries; attempt++) {
            try {
                HttpHeaders headers = new HttpHeaders();
                headers.setContentType(MediaType.APPLICATION_JSON);
                HttpEntity<Map<String, String>> entity = new HttpEntity<>(requestBody, headers);
                
                ResponseEntity<Void> response = restTemplate.postForEntity(url, entity, Void.class);
                
                if (response.getStatusCode().is2xxSuccessful()) {
                    log.info("Job resume initiated successfully for cohort: {}", cohortId);
                    return; // Return immediately - status updates will come via Kafka
                } else {
                    log.warn("Job resume initiation failed for cohort: {}, status: {} (attempt {}/{})", 
                        cohortId, response.getStatusCode(), attempt, maxRetries);
                    
                    if (attempt < maxRetries) {
                        Thread.sleep(retryDelayMs * attempt);
                        continue;
                    } else {
                        throw new RuntimeException("Failed to initiate resume after " + maxRetries + " attempts");
                    }
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                log.error("Interrupted while initiating resume for cohort: {}", cohortId);
                throw new RuntimeException("Interrupted while initiating resume", e);
            } catch (Exception e) {
                log.warn("Failed to initiate resume for cohort: {} (attempt {}/{}): {}", 
                    cohortId, attempt, maxRetries, e.getMessage());
                
                if (attempt < maxRetries) {
                    try {
                        Thread.sleep(retryDelayMs * attempt);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        throw new RuntimeException("Interrupted during retry", ie);
                    }
                } else {
                    log.error("Failed to initiate resume for cohort: {} after {} attempts", cohortId, maxRetries, e);
                    throw new RuntimeException("Failed to initiate resume after " + maxRetries + " attempts", e);
                }
            }
        }
    }

    public void resumeJobAndWait(UUID cohortId, String savepointPath, int timeoutSeconds) {
        String url = orchestratorUrl + "/api/v1/jobs/" + cohortId + "/resume";
        log.info("Requesting job resume for cohort: {} (savepoint: {}) and waiting for completion (timeout: {}s)", 
            cohortId, savepointPath, timeoutSeconds);

        int maxRetries = 3;
        long retryDelayMs = 1000;
        
        // Initiate resume
        for (int attempt = 1; attempt <= maxRetries; attempt++) {
            try {
                HttpEntity<?> request = null;
                if (savepointPath != null && !savepointPath.isEmpty()) {
                    request = new HttpEntity<>(java.util.Map.of("savepointPath", savepointPath));
                }
                
                ResponseEntity<Void> response = restTemplate.postForEntity(url, request, Void.class);
                
                if (response.getStatusCode().is2xxSuccessful()) {
                    log.info("Job resume initiated for cohort: {}", cohortId);
                    break;
                } else {
                    log.warn("Job resume failed for cohort: {}, status: {} (attempt {}/{})", 
                        cohortId, response.getStatusCode(), attempt, maxRetries);
                    
                    if (attempt < maxRetries) {
                        Thread.sleep(retryDelayMs * attempt);
                        continue;
                    } else {
                        throw new RuntimeException("Failed to initiate resume after " + maxRetries + " attempts");
                    }
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                log.error("Interrupted while resuming job for cohort: {}", cohortId);
                throw new RuntimeException("Interrupted while resuming job", e);
            } catch (Exception e) {
                log.warn("Failed to resume job for cohort: {} (attempt {}/{}): {}", 
                    cohortId, attempt, maxRetries, e.getMessage());
                
                if (attempt < maxRetries) {
                    try {
                        Thread.sleep(retryDelayMs * attempt);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        throw new RuntimeException("Interrupted during retry", ie);
                    }
                } else {
                    log.error("Failed to resume job for cohort: {} after {} attempts", cohortId, maxRetries, e);
                    throw new RuntimeException("Failed to resume job after " + maxRetries + " attempts", e);
                }
            }
        }

        // Poll for job status until RUNNING or FAILED
        long startTime = System.currentTimeMillis();
        long timeoutMs = timeoutSeconds * 1000L;
        long pollIntervalMs = 2000; // Poll every 2 seconds
        
        while (System.currentTimeMillis() - startTime < timeoutMs) {
            try {
                Map<String, Object> jobStatus = getJobStatus(cohortId);
                if (jobStatus != null) {
                    Object statusObj = jobStatus.get("status");
                    String status = statusObj != null ? statusObj.toString() : null;
                    
                    if ("RUNNING".equals(status)) {
                        log.info("Job resume completed successfully for cohort: {}", cohortId);
                        return;
                    } else if ("FAILED".equals(status)) {
                        Object errorObj = jobStatus.get("errorMessage");
                        String errorMessage = errorObj != null ? errorObj.toString() : "Unknown error";
                        throw new RuntimeException("Job resume failed: " + errorMessage);
                    } else if ("PAUSED".equals(status) || "DEPLOYING".equals(status) || "PENDING".equals(status)) {
                        // Transitional state, continue polling
                        log.debug("Job in transitional state for cohort: {} (status: {}), waiting...", cohortId, status);
                    }
                } else {
                    // Job status not found yet, might still be processing
                    log.debug("Job status not available yet for cohort: {}, waiting...", cohortId);
                }
                
                Thread.sleep(pollIntervalMs);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new RuntimeException("Interrupted while waiting for job resume", e);
            } catch (RuntimeException e) {
                // Re-throw resume failures
                throw e;
            } catch (Exception e) {
                log.warn("Error polling job status for cohort: {}, continuing...", cohortId, e);
                try {
                    Thread.sleep(pollIntervalMs);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    throw new RuntimeException("Interrupted while polling job status", ie);
                }
            }
        }
        
        // Timeout reached - check final status
        Map<String, Object> finalStatus = getJobStatus(cohortId);
        if (finalStatus != null) {
            Object statusObj = finalStatus.get("status");
            String status = statusObj != null ? statusObj.toString() : null;
            if ("FAILED".equals(status)) {
                Object errorObj = finalStatus.get("errorMessage");
                String errorMessage = errorObj != null ? errorObj.toString() : "Unknown error";
                throw new RuntimeException("Job resume failed: " + errorMessage);
            }
            if ("RUNNING".equals(status)) {
                log.info("Job resume completed successfully for cohort: {} (after timeout check)", cohortId);
                return;
            }
        }
        
        throw new RuntimeException("Job resume timed out after " + timeoutSeconds + " seconds. Job may not be running yet.");
    }

    public void deleteJob(UUID cohortId) {
        String url = orchestratorUrl + "/api/v1/jobs/" + cohortId;
        log.info("Requesting job deletion for cohort: {}", cohortId);

        try {
            restTemplate.delete(url);
            log.info("Job deletion initiated for cohort: {}", cohortId);
        } catch (Exception e) {
            log.error("Failed to delete job for cohort: {}", cohortId, e);
            // Don't throw - allow cohort deletion to proceed
        }
    }

    public Map<String, Object> getJobStatus(UUID cohortId) {
        String url = orchestratorUrl + "/api/v1/jobs/" + cohortId;
        
        try {
            ResponseEntity<Map> response = restTemplate.getForEntity(url, Map.class);
            if (response.getStatusCode().is2xxSuccessful()) {
                return response.getBody();
            }
            return null;
        } catch (Exception e) {
            log.debug("Failed to get job status for cohort: {} - {}", cohortId, e.getMessage());
            return null;
        }
    }

    public boolean isOrchestratorAvailable() {
        String url = orchestratorUrl + "/actuator/health";
        
        try {
            ResponseEntity<Map> response = restTemplate.getForEntity(url, Map.class);
            return response.getStatusCode().is2xxSuccessful();
        } catch (Exception e) {
            return false;
        }
    }
}
