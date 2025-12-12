package com.cred.cohort.orchestrator.controller;

import com.cred.cohort.orchestrator.model.JobState;
import com.cred.cohort.orchestrator.service.FlinkJobManager;
import com.cred.cohort.orchestrator.service.FlinkRestClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

@Slf4j
@RestController
@RequestMapping("/api/v1/jobs")
@RequiredArgsConstructor
public class JobController {

    private final FlinkJobManager flinkJobManager;
    private final FlinkRestClient flinkRestClient;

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

    @PostMapping("/{cohortId}/pause")
    public ResponseEntity<Void> pauseJob(@PathVariable("cohortId") String cohortId) {
        // Run pause operation asynchronously - status updates will be sent via Kafka
        new Thread(() -> {
            try {
        flinkJobManager.pauseJob(cohortId);
            } catch (Exception e) {
                log.error("Error in async pause operation for cohort: {}", cohortId, e);
            }
        }).start();
        return ResponseEntity.accepted().build();
    }

    @PostMapping("/{cohortId}/resume")
    public ResponseEntity<Void> resumeJob(
            @PathVariable("cohortId") String cohortId,
            @RequestBody(required = false) Map<String, String> request) {
        String savepointPath = request != null ? request.get("savepointPath") : null;
        // Run resume operation asynchronously - status updates will be sent via Kafka
        new Thread(() -> {
            try {
        flinkJobManager.resumeJob(cohortId, savepointPath);
            } catch (Exception e) {
                log.error("Error in async resume operation for cohort: {}", cohortId, e);
            }
        }).start();
        return ResponseEntity.accepted().build();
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
