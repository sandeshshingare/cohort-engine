package com.cred.cohort.orchestrator.config;

import com.cred.cohort.orchestrator.service.FlinkJobManager;
import com.cred.cohort.orchestrator.service.FlinkRestClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import java.io.File;

/**
 * Initializes Flink JAR on application startup.
 * Ensures the JAR is uploaded to Flink cluster so jobs can be deployed immediately.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class FlinkJarInitializer implements ApplicationRunner {

    private final FlinkJobManager flinkJobManager;
    private final FlinkRestClient flinkRestClient;

    @Value("${cohort.flink.jar-path:/opt/flink/usrlib/cohort-flink-job.jar}")
    private String jarPath;

    @Value("${cohort.flink.jar-id:}")
    private String configuredJarId;

    @Override
    public void run(ApplicationArguments args) {
        // If JAR ID is already configured, skip upload
        if (configuredJarId != null && !configuredJarId.isEmpty()) {
            log.info("Flink JAR ID already configured: {}", configuredJarId);
            return;
        }

        // Check if JAR already exists in Flink
        try {
            var existingJars = flinkRestClient.listJars();
            if (!existingJars.isEmpty()) {
                log.info("Flink JAR already uploaded: {}", existingJars);
                return;
            }
        } catch (Exception e) {
            log.warn("Failed to check existing JARs (Flink may not be ready yet), will attempt upload: {}", e.getMessage());
        }

        // Try to upload JAR from configured path
        File jarFile = new File(jarPath);
        if (!jarFile.exists()) {
            // Try alternative paths
            String[] alternativePaths = {
                "/opt/flink/usrlib/cohort-flink-job-1.0.0-SNAPSHOT.jar",
                "./cohort-flink-job/target/cohort-flink-job-1.0.0-SNAPSHOT.jar",
                "../cohort-flink-job/target/cohort-flink-job-1.0.0-SNAPSHOT.jar"
            };
            
            boolean found = false;
            for (String altPath : alternativePaths) {
                File altFile = new File(altPath);
                if (altFile.exists()) {
                    jarFile = altFile;
                    found = true;
                    log.info("Found JAR at alternative path: {}", altPath);
                    break;
                }
            }
            
            if (!found) {
                log.warn("Flink JAR not found at {} or alternative paths. Jobs may fail to deploy until JAR is uploaded manually.", jarPath);
                return;
            }
        }

        try {
            log.info("Uploading Flink JAR from: {}", jarFile.getAbsolutePath());
            String jarId = flinkJobManager.uploadJar(jarFile.getAbsolutePath());
            log.info("Flink JAR uploaded successfully with ID: {}", jarId);
        } catch (Exception e) {
            log.error("Failed to upload Flink JAR on startup. Jobs may fail to deploy. Error: {}", e.getMessage());
            log.debug("JAR upload error details", e);
        }
    }
}

