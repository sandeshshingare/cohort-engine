package com.cred.cohort.orchestrator.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.extern.slf4j.Slf4j;
import org.apache.hc.client5.http.classic.HttpClient;
import org.apache.hc.client5.http.config.RequestConfig;
import org.apache.hc.client5.http.impl.classic.HttpClientBuilder;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManager;
import org.apache.hc.core5.util.Timeout;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.*;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestTemplate;

import java.io.File;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * REST client for Flink JobManager API.
 * Handles job submission, status, savepoints, and cancellation.
 */
@Slf4j
@Component
public class FlinkRestClient {

    private final RestTemplate restTemplate;
    private final ObjectMapper objectMapper;

    @Value("${cohort.flink.jobmanager-url:http://flink-jobmanager:8081}")
    private String jobManagerUrl;

    @Value("${cohort.flink.jar-path:/opt/flink/usrlib/cohort-flink-job.jar}")
    private String defaultJarPath;
    
    @Value("${cohort.flink.default-parallelism:2}")
    private int defaultParallelism;

    public FlinkRestClient() {
        // Connection pool configuration
        PoolingHttpClientConnectionManager connectionManager = new PoolingHttpClientConnectionManager();
        connectionManager.setMaxTotal(100);
        connectionManager.setDefaultMaxPerRoute(20);

        // Request configuration with timeouts
        RequestConfig requestConfig = RequestConfig.custom()
                .setConnectTimeout(Timeout.ofSeconds(10))
                .setConnectionRequestTimeout(Timeout.ofSeconds(5))
                .setResponseTimeout(Timeout.ofSeconds(60)) // Longer timeout for Flink operations
                .build();

        // HTTP client with connection pooling
        HttpClient httpClient = HttpClientBuilder.create()
                .setConnectionManager(connectionManager)
                .setDefaultRequestConfig(requestConfig)
                .evictIdleConnections(Timeout.of(30, TimeUnit.SECONDS))
                .evictExpiredConnections()
                .build();

        // Use HttpComponentsClientHttpRequestFactory for PATCH support (Spring Boot 3.x uses HttpClient 5)
        RestTemplate template;
        try {
            org.springframework.http.client.HttpComponentsClientHttpRequestFactory factory = 
                new org.springframework.http.client.HttpComponentsClientHttpRequestFactory(httpClient);
            // Timeouts are already configured in RequestConfig, no need to set again
            template = new RestTemplate(factory);
            log.debug("HttpComponentsClientHttpRequestFactory configured successfully with connection pooling");
        } catch (Exception e) {
            // Fallback to default if Apache HttpClient is not available
            log.warn("Apache HttpClient not available, PATCH may not work: {}", e.getMessage());
            template = new RestTemplate();
        }
        this.restTemplate = template;
        this.objectMapper = new ObjectMapper();
    }

    /**
     * Upload JAR to Flink cluster.
     * @return JAR ID for submission
     */
    public String uploadJar(String jarPath) {
        String url = jobManagerUrl + "/jars/upload";
        log.info("Uploading JAR: {} to {}", jarPath, url);

        File jarFile = new File(jarPath);
        if (!jarFile.exists()) {
            throw new RuntimeException("JAR file not found: " + jarPath);
        }

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.MULTIPART_FORM_DATA);

        MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
        body.add("jarfile", new FileSystemResource(jarFile));

        HttpEntity<MultiValueMap<String, Object>> request = new HttpEntity<>(body, headers);

        try {
            ResponseEntity<JsonNode> response = restTemplate.postForEntity(url, request, JsonNode.class);
            
            if (response.getStatusCode().is2xxSuccessful() && response.getBody() != null) {
                String filename = response.getBody().get("filename").asText();
                // Extract JAR ID from filename (format: /jars/<jar-id>)
                String jarId = filename.substring(filename.lastIndexOf("/") + 1);
                log.info("JAR uploaded successfully: {}", jarId);
                return jarId;
            }
            
            throw new RuntimeException("Failed to upload JAR: " + response.getStatusCode());
        } catch (Exception e) {
            log.error("JAR upload failed", e);
            throw new RuntimeException("JAR upload failed", e);
        }
    }

    /**
     * List uploaded JARs.
     */
    public List<String> listJars() {
        String url = jobManagerUrl + "/jars";
        
        try {
            ResponseEntity<JsonNode> response = restTemplate.getForEntity(url, JsonNode.class);
            
            if (response.getStatusCode().is2xxSuccessful() && response.getBody() != null) {
                ArrayNode files = (ArrayNode) response.getBody().get("files");
                return files.findValuesAsText("id");
            }
            
            return List.of();
        } catch (Exception e) {
            log.error("Failed to list JARs", e);
            return List.of();
        }
    }

    /**
     * Submit a job from an uploaded JAR.
     * @return Flink Job ID
     */
    public String submitJob(String jarId, String entryClass, Map<String, String> programArgs) {
        return submitJob(jarId, entryClass, programArgs, null);
    }

    /**
     * Submit a job from an uploaded JAR, optionally restoring from a savepoint.
     * @param savepointPath Path to savepoint for restore (null for fresh start)
     * @return Flink Job ID
     */
    public String submitJob(String jarId, String entryClass, Map<String, String> programArgs, String savepointPath) {
        String url = jobManagerUrl + "/jars/" + jarId + "/run";
        log.info("Submitting job from JAR: {}, entry: {}, savepoint: {}", jarId, entryClass, savepointPath);

        ObjectNode requestBody = objectMapper.createObjectNode();
        requestBody.put("entryClass", entryClass);
        requestBody.put("parallelism", defaultParallelism);

        // Set savepoint restore path if provided
        if (savepointPath != null && !savepointPath.isEmpty()) {
            requestBody.put("savepointPath", savepointPath);
            requestBody.put("allowNonRestoredState", true);
            log.info("Restoring job from savepoint: {}", savepointPath);
        }

        // Build program arguments (exclude savepoint-related args)
        StringBuilder argsBuilder = new StringBuilder();
        for (Map.Entry<String, String> entry : programArgs.entrySet()) {
            if (!entry.getKey().equals("fromSavepoint")) {
            argsBuilder.append("--").append(entry.getKey()).append(" ").append(entry.getValue()).append(" ");
            }
        }
        requestBody.put("programArgs", argsBuilder.toString().trim());

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);

        try {
            ResponseEntity<JsonNode> response = restTemplate.postForEntity(
                    url, 
                    new HttpEntity<>(requestBody.toString(), headers), 
                    JsonNode.class
            );
            
            if (response.getStatusCode().is2xxSuccessful() && response.getBody() != null) {
                String jobId = response.getBody().get("jobid").asText();
                log.info("Job submitted successfully: {}", jobId);
                return jobId;
            }
            
            // Extract error message from response body if available
            String errorMsg = "Failed to submit job: " + response.getStatusCode();
            if (response.getBody() != null) {
                JsonNode errorNode = response.getBody().get("errors");
                if (errorNode != null && errorNode.isArray() && errorNode.size() > 0) {
                    errorMsg = errorNode.get(0).asText();
                } else if (response.getBody().has("message")) {
                    errorMsg = response.getBody().get("message").asText();
                }
            }
            throw new RuntimeException(errorMsg);
        } catch (org.springframework.web.client.HttpClientErrorException | org.springframework.web.client.HttpServerErrorException e) {
            // Extract error message from HTTP error response
            String errorMsg = e.getMessage();
            try {
                if (e.getResponseBodyAsString() != null && !e.getResponseBodyAsString().isEmpty()) {
                    JsonNode errorBody = objectMapper.readTree(e.getResponseBodyAsString());
                    if (errorBody.has("errors") && errorBody.get("errors").isArray() && errorBody.get("errors").size() > 0) {
                        errorMsg = errorBody.get("errors").get(0).asText();
                    } else if (errorBody.has("message")) {
                        errorMsg = errorBody.get("message").asText();
                    }
                }
            } catch (Exception parseEx) {
                log.debug("Could not parse error response body", parseEx);
            }
            log.error("Job submission failed: {}", errorMsg, e);
            throw new RuntimeException("Job submission failed: " + errorMsg, e);
        } catch (Exception e) {
            log.error("Job submission failed", e);
            throw new RuntimeException("Job submission failed: " + e.getMessage(), e);
        }
    }

    /**
     * Get job status.
     */
    public String getJobStatus(String jobId) {
        String url = jobManagerUrl + "/jobs/" + jobId;

        try {
            ResponseEntity<JsonNode> response = restTemplate.getForEntity(url, JsonNode.class);
            
            if (response.getStatusCode().is2xxSuccessful() && response.getBody() != null) {
                return response.getBody().get("state").asText();
            }
            
            return "UNKNOWN";
        } catch (Exception e) {
            log.warn("Failed to get job status: {}", e.getMessage());
            return "UNKNOWN";
        }
    }

    /**
     * Trigger savepoint for a running job.
     * @return Savepoint path
     */
    public String triggerSavepoint(String jobId, String targetDirectory) {
        String url = jobManagerUrl + "/jobs/" + jobId + "/savepoints";
        log.info("Triggering savepoint for job: {}", jobId);

        ObjectNode requestBody = objectMapper.createObjectNode();
        requestBody.put("target-directory", targetDirectory);
        requestBody.put("cancel-job", false);

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);

        try {
            ResponseEntity<JsonNode> response = restTemplate.postForEntity(
                    url,
                    new HttpEntity<>(requestBody.toString(), headers),
                    JsonNode.class
            );

            if (response.getStatusCode().is2xxSuccessful() && response.getBody() != null) {
                String triggerId = response.getBody().get("request-id").asText();
                
                // Poll for completion
                return pollSavepointStatus(jobId, triggerId);
            }

            throw new RuntimeException("Failed to trigger savepoint");
        } catch (Exception e) {
            log.error("Savepoint trigger failed", e);
            throw new RuntimeException("Savepoint failed", e);
        }
    }

    private String pollSavepointStatus(String jobId, String triggerId) {
        String url = jobManagerUrl + "/jobs/" + jobId + "/savepoints/" + triggerId;

        for (int i = 0; i < 60; i++) {
            try {
                Thread.sleep(1000);
                
                ResponseEntity<JsonNode> response = restTemplate.getForEntity(url, JsonNode.class);
                
                if (response.getStatusCode().is2xxSuccessful() && response.getBody() != null) {
                    JsonNode body = response.getBody();
                    log.debug("Savepoint status response: {}", body);
                    
                    JsonNode status = body.get("status");
                    if (status == null) {
                        log.warn("No status field in response, continuing to poll...");
                        continue;
                    }
                    
                    JsonNode idNode = status.get("id");
                    if (idNode == null) {
                        log.warn("No id field in status, continuing to poll...");
                        continue;
                    }
                    
                    String state = idNode.asText();
                    log.debug("Savepoint state: {}", state);
                    
                    if ("COMPLETED".equals(state)) {
                        JsonNode operation = body.get("operation");
                        if (operation != null) {
                            JsonNode locationNode = operation.get("location");
                            if (locationNode != null && !locationNode.isNull()) {
                                return locationNode.asText();
                            }
                            // Try alternative path for savepoint location
                            JsonNode savepointNode = operation.path("savepoint").path("location");
                            if (!savepointNode.isMissingNode()) {
                                return savepointNode.asText();
                            }
                        }
                        // If completed but no location, construct expected path
                        log.warn("Savepoint completed but no location in response");
                        return null;
                    } else if ("FAILED".equals(state)) {
                        JsonNode operation = body.get("operation");
                        String failureCause = operation != null ? operation.path("failure-cause").asText("Unknown") : "Unknown";
                        throw new RuntimeException("Savepoint failed: " + failureCause);
                    }
                    // IN_PROGRESS - continue polling
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new RuntimeException("Savepoint polling interrupted");
            }
        }

        throw new RuntimeException("Savepoint timeout");
    }

    /**
     * Stop job with savepoint.
     * @return Savepoint path
     */
    public String stopWithSavepoint(String jobId, String targetDirectory) {
        String url = jobManagerUrl + "/jobs/" + jobId + "/stop";
        log.info("Stopping job with savepoint: {}", jobId);

        ObjectNode requestBody = objectMapper.createObjectNode();
        requestBody.put("targetDirectory", targetDirectory);
        requestBody.put("drain", false);

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);

        try {
            ResponseEntity<JsonNode> response = restTemplate.postForEntity(
                    url,
                    new HttpEntity<>(requestBody.toString(), headers),
                    JsonNode.class
            );

            if (response.getStatusCode().is2xxSuccessful() && response.getBody() != null) {
                String triggerId = response.getBody().get("request-id").asText();
                return pollSavepointStatus(jobId, triggerId);
            }

            throw new RuntimeException("Failed to stop job");
        } catch (Exception e) {
            log.error("Stop with savepoint failed", e);
            throw new RuntimeException("Stop failed", e);
        }
    }

    /**
     * Cancel job without savepoint.
     */
    public void cancelJob(String jobId) {
        String url = jobManagerUrl + "/v1/jobs/" + jobId;
        log.info("Cancelling job: {}", jobId);

        try {
            // Flink REST API v1 uses PATCH with empty body for cancellation
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            HttpEntity<String> entity = new HttpEntity<>("{}", headers);
            restTemplate.exchange(url, org.springframework.http.HttpMethod.PATCH, entity, Void.class);
            log.info("Job cancelled: {}", jobId);
        } catch (Exception e) {
            log.error("Job cancellation failed", e);
            throw new RuntimeException("Cancellation failed", e);
        }
    }

    /**
     * Check if Flink cluster is available.
     */
    public boolean isClusterAvailable() {
        String url = jobManagerUrl + "/overview";

        try {
            ResponseEntity<JsonNode> response = restTemplate.getForEntity(url, JsonNode.class);
            return response.getStatusCode().is2xxSuccessful();
        } catch (Exception e) {
            log.warn("Flink cluster not available: {}", e.getMessage());
            return false;
        }
    }
}

