package com.cred.cohort.orchestrator.controller;

import com.cred.cohort.orchestrator.model.JobState;
import com.cred.cohort.orchestrator.service.AsyncJobService;
import com.cred.cohort.orchestrator.service.FlinkJobManager;
import com.cred.cohort.orchestrator.service.FlinkRestClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/**
 * REST controller for Flink job management operations.
 * 
 * Long-running operations (pause, resume, deploy) are handled asynchronously
 * using managed thread pools to prevent resource exhaustion.
 * 
 * Status updates are sent via Kafka to cohort-admin service.
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/jobs")
@RequiredArgsConstructor
public class JobController {

    private final FlinkJobManager flinkJobManager;
    private final FlinkRestClient flinkRestClient;
    private final AsyncJobService asyncJobService;

    @GetMapping("/{cohortId}")
    public ResponseEntity<JobState> getJobState(@PathVariable("cohortId") String cohortId) {
        JobState state = flinkJobManager.getJobState(cohortId);
        if (state == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(state);
    }

    @PostMapping("/{cohortId}/deploy")
    public ResponseEntity<Map<String, String>> deployJob(@PathVariable("cohortId") String cohortId) {
        flinkJobManager.deployJob(cohortId);
        return ResponseEntity.accepted().body(Map.of(
                "cohortId", cohortId,
                "status", "DEPLOYING"
        ));
    }

    /**
     * Pause a running job by creating a savepoint and stopping it.
     * This is a long-running operation executed asynchronously.
     * 
     * @param cohortId Cohort ID to pause
     * @return 202 Accepted - operation will complete asynchronously
     */
    @PostMapping("/{cohortId}/pause")
    public ResponseEntity<Map<String, String>> pauseJob(@PathVariable("cohortId") String cohortId) {
        log.info("Received pause request for cohort: {}", cohortId);
        
        // Submit to managed thread pool - returns immediately
        asyncJobService.pauseJobAsync(cohortId)
            .exceptionally(ex -> {
                // Exception already logged and handled in AsyncJobService
                // Just log at controller level for request tracking
                log.warn("Pause operation failed for cohort: {} - {}", cohortId, ex.getMessage());
                return null;
            });
        
        return ResponseEntity.accepted().body(Map.of(
            "cohortId", cohortId,
            "status", "PAUSE_REQUESTED",
            "message", "Pause operation initiated. Status updates will be sent via Kafka."
        ));
    }

    /**
     * Resume a paused job from savepoint.
     * This is a long-running operation executed asynchronously.
     * 
     * @param cohortId Cohort ID to resume
     * @param request Optional request body containing savepointPath
     * @return 202 Accepted - operation will complete asynchronously
     */
    @PostMapping("/{cohortId}/resume")
    public ResponseEntity<Map<String, String>> resumeJob(
            @PathVariable("cohortId") String cohortId,
            @RequestBody(required = false) Map<String, String> request) {
        
        String savepointPath = request != null ? request.get("savepointPath") : null;
        log.info("Received resume request for cohort: {} with savepoint: {}", 
            cohortId, savepointPath != null ? savepointPath : "none");
        
        // Submit to managed thread pool - returns immediately
        asyncJobService.resumeJobAsync(cohortId, savepointPath)
            .exceptionally(ex -> {
                // Exception already logged and handled in AsyncJobService
                log.warn("Resume operation failed for cohort: {} - {}", cohortId, ex.getMessage());
                return null;
            });
        
        return ResponseEntity.accepted().body(Map.of(
            "cohortId", cohortId,
            "status", "RESUME_REQUESTED",
            "message", "Resume operation initiated. Status updates will be sent via Kafka.",
            "savepointPath", savepointPath != null ? savepointPath : "none"
        ));
    }

    @DeleteMapping("/{cohortId}")
    public ResponseEntity<Void> deleteJob(@PathVariable("cohortId") String cohortId) {
        flinkJobManager.deleteJob(cohortId);
        return ResponseEntity.accepted().build();
    }

    @PostMapping("/jar/upload")
    public ResponseEntity<Map<String, String>> uploadJar(@RequestParam("file") MultipartFile file) {
        try {
            Path tempFile = Files.createTempFile("flink-job-", ".jar");
            file.transferTo(tempFile.toFile());
            
            String jarId = flinkJobManager.uploadJar(tempFile.toString());
            
            Files.deleteIfExists(tempFile);
            
            return ResponseEntity.ok(Map.of(
                    "jarId", jarId,
                    "message", "JAR uploaded successfully"
            ));
        } catch (IOException e) {
            return ResponseEntity.internalServerError().body(Map.of(
                    "error", "Failed to upload JAR: " + e.getMessage()
            ));
        }
    }

    @GetMapping("/jars")
    public ResponseEntity<List<String>> listJars() {
        return ResponseEntity.ok(flinkRestClient.listJars());
    }

    @GetMapping("/cluster/status")
    public ResponseEntity<Map<String, Object>> clusterStatus() {
        boolean available = flinkRestClient.isClusterAvailable();
        return ResponseEntity.ok(Map.of(
                "available", available,
                "url", "http://flink-jobmanager:8081"
        ));
    }
}
