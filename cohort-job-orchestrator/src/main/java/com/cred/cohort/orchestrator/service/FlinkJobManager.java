package com.cred.cohort.orchestrator.service;

import com.cred.cohort.orchestrator.model.JobState;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Manages Flink job lifecycle using REST API.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FlinkJobManager {

    private final FlinkRestClient flinkClient;
    private final JobStatusNotifier statusNotifier;
    
    // Expose flinkClient for initialization
    public FlinkRestClient getFlinkClient() {
        return flinkClient;
    }

    // Job state cache
    private final Map<String, JobState> jobStates = new ConcurrentHashMap<>();

    @Value("${cohort.flink.jar-id:}")
    private String defaultJarId;

    @Value("${cohort.flink.entry-class:com.cred.cohort.flink.CohortFlinkJob}")
    private String entryClass;

    @Value("${cohort.flink.savepoint-dir:file:///tmp/flink-savepoints}")
    private String savepointDir;

    @Value("${cohort.admin-service.url:http://cohort-admin:8080}")
    private String adminServiceUrl;

    @Value("${cohort.kafka.bootstrap-servers:kafka:29092}")
    private String kafkaBootstrapServers;

    @Value("${cohort.schema-registry.url:http://schema-registry:8085}")
    private String schemaRegistryUrl;

    /**
     * Deploy a new Flink job for a cohort.
     */
    public void deployJob(String cohortId) {
        log.info("Deploying Flink job for cohort: {}", cohortId);
        updateState(cohortId, JobState.JobStatus.DEPLOYING, null, null);

        try {
            // Check cluster availability
            if (!flinkClient.isClusterAvailable()) {
                throw new RuntimeException("Flink cluster not available");
            }

            // Get or find JAR ID
            String jarId = getJarId();
            if (jarId == null) {
                throw new RuntimeException("No Flink JAR available. Upload JAR first.");
            }

            // Build program arguments
            Map<String, String> programArgs = new HashMap<>();
            programArgs.put("cohort-id", cohortId);
            programArgs.put("admin-service-url", adminServiceUrl);
            programArgs.put("kafka-bootstrap-servers", kafkaBootstrapServers);
            programArgs.put("schema-registry-url", schemaRegistryUrl);

            // Submit job
            String flinkJobId = flinkClient.submitJob(jarId, entryClass, programArgs);

            updateState(cohortId, JobState.JobStatus.RUNNING, flinkJobId, null);
            statusNotifier.notifyStatus(cohortId, "RUNNING", flinkJobId, null);

            log.info("Flink job deployed: {} for cohort: {}", flinkJobId, cohortId);

        } catch (Exception e) {
            log.error("Failed to deploy job for cohort: {}", cohortId, e);
            String errorMessage = e.getMessage() != null ? e.getMessage() : "Unknown error during job deployment";
            updateState(cohortId, JobState.JobStatus.FAILED, null, errorMessage);
            statusNotifier.notifyStatus(cohortId, "FAILED", null, null, errorMessage);
        }
    }

    /**
     * Pause a running job with savepoint.
     */
    public void pauseJob(String cohortId) {
        log.info("Pausing job for cohort: {} (async operation)", cohortId);

        JobState state = jobStates.get(cohortId);
        if (state == null || state.getFlinkJobId() == null) {
            log.warn("No running job found for cohort: {}", cohortId);
            // Notify that pause cannot proceed
            statusNotifier.notifyStatus(cohortId, "FAILED", null, null, "No running job found to pause");
            return;
        }
        
        // Send initial status update indicating pause operation started
        statusNotifier.notifyStatus(cohortId, "DEPLOYING", state.getFlinkJobId(), null);

        String flinkJobId = state.getFlinkJobId();
        String savepointPath = null;
        
        try {
            // Try to stop with savepoint first - this will stop the job AND create a savepoint
            String expectedSavepointDir = savepointDir + "/" + cohortId;
            try {
                log.info("Stopping job {} with savepoint to directory: {}", flinkJobId, expectedSavepointDir);
                savepointPath = flinkClient.stopWithSavepoint(flinkJobId, expectedSavepointDir);
                
                // If Flink didn't return the path explicitly, use expected location
                if (savepointPath == null || savepointPath.isEmpty()) {
                    log.warn("Savepoint path not returned by Flink, using expected directory: {}", expectedSavepointDir);
                    savepointPath = expectedSavepointDir;
                } else {
                    log.info("Savepoint created successfully at: {}", savepointPath);
                }
            } catch (Exception savepointEx) {
                log.error("Stop with savepoint failed for job {}: {}", flinkJobId, savepointEx.getMessage(), savepointEx);
                // Cancel job without savepoint as fallback
                log.warn("Falling back to cancel job {} without savepoint", flinkJobId);
                try {
                    flinkClient.cancelJob(flinkJobId);
                } catch (Exception cancelEx) {
                    log.error("Failed to cancel job {} as fallback", flinkJobId, cancelEx);
                    throw new RuntimeException("Failed to stop job with savepoint and fallback cancel also failed", cancelEx);
                }
                // No savepoint available
                savepointPath = null;
            }
            
            // Verify job is actually STOPPED after savepoint completes
            // The /stop endpoint should stop the job, but we verify it's actually stopped
            int maxVerificationAttempts = 15; // 30 seconds total (15 * 2s)
            boolean jobStopped = false;
            
            log.info("Verifying job {} is stopped after savepoint operation...", flinkJobId);
            
            for (int attempt = 1; attempt <= maxVerificationAttempts; attempt++) {
            try {
                String jobStatus = flinkClient.getJobStatus(flinkJobId);
                    if ("CANCELED".equals(jobStatus) || "FINISHED".equals(jobStatus) || "FAILED".equals(jobStatus)) {
                        log.info("Job {} confirmed STOPPED (status: {})", flinkJobId, jobStatus);
                        jobStopped = true;
                        break;
                    } else if ("RUNNING".equals(jobStatus) || "CREATED".equals(jobStatus) || "INITIALIZING".equals(jobStatus)) {
                        log.warn("Job {} still RUNNING after stop with savepoint (attempt {}/{}), waiting for stop to complete...", 
                            flinkJobId, attempt, maxVerificationAttempts);
                        if (attempt == maxVerificationAttempts) {
                            // Last attempt - force cancel since stop didn't work
                            log.error("Job {} still running after {} attempts, forcing cancel (savepoint may be incomplete)", 
                                flinkJobId, maxVerificationAttempts);
                    flinkClient.cancelJob(flinkJobId);
                            Thread.sleep(3000); // Wait for cancellation
                            // Check one more time
                            String finalStatus = flinkClient.getJobStatus(flinkJobId);
                            if ("CANCELED".equals(finalStatus) || "FINISHED".equals(finalStatus) || "FAILED".equals(finalStatus)) {
                                jobStopped = true;
                                log.warn("Job {} canceled forcefully - savepoint may not be usable", flinkJobId);
                                savepointPath = null; // Invalidate savepoint since we had to cancel
                            }
                        } else {
                            Thread.sleep(2000); // Wait 2 seconds before next check
                        }
                    } else {
                        // Unknown/transitional status, log and continue checking
                        log.debug("Job {} in status: {} (attempt {}/{}), continuing to check...", 
                            flinkJobId, jobStatus, attempt, maxVerificationAttempts);
                    Thread.sleep(2000);
                }
            } catch (Exception statusEx) {
                    if (attempt == maxVerificationAttempts) {
                        log.warn("Could not verify job status after {} attempts, assuming stopped: {}", 
                            maxVerificationAttempts, statusEx.getMessage());
                        jobStopped = true; // Assume stopped if we can't check
                    } else {
                        log.debug("Error checking job status (attempt {}/{}): {}, retrying...", 
                            attempt, maxVerificationAttempts, statusEx.getMessage());
                        try {
                            Thread.sleep(2000);
                        } catch (InterruptedException ie) {
                            Thread.currentThread().interrupt();
                            throw new RuntimeException("Interrupted while verifying job pause", ie);
                        }
                    }
                }
            }
            
            if (!jobStopped) {
                log.error("Failed to confirm job {} is STOPPED after {} verification attempts", flinkJobId, maxVerificationAttempts);
                throw new RuntimeException("Failed to verify job is stopped after pause operation - job may still be running");
            }
            
            log.info("Job {} successfully STOPPED and savepoint saved at: {}", flinkJobId, savepointPath != null ? savepointPath : "N/A");

            // Store savepoint path and clear Flink job ID since job is stopped
            // The job is stopped, so we keep the old flinkJobId for reference but mark as paused
            state.setSavepointPath(savepointPath);
            // Update state to PAUSED - job is stopped, savepoint is saved
            updateState(cohortId, JobState.JobStatus.PAUSED, flinkJobId, null);
            
            // Include savepoint path in notification for persistence
            // Note: flinkJobId here is the OLD stopped job ID, not a running job
            statusNotifier.notifyStatus(cohortId, "PAUSED", flinkJobId, savepointPath);

            log.info("Job {} STOPPED and paused with savepoint: {} for cohort: {}", flinkJobId, savepointPath, cohortId);

        } catch (Exception e) {
            log.error("Failed to pause job for cohort: {}", cohortId, e);
            // Try to cancel job as fallback
            try {
                flinkClient.cancelJob(flinkJobId);
            } catch (Exception cancelEx) {
                log.error("Failed to cancel job {} as fallback", flinkJobId, cancelEx);
            }
            String errorMessage = e.getMessage() != null ? e.getMessage() : "Unknown error during job pause";
            statusNotifier.notifyStatus(cohortId, "FAILED", flinkJobId, null, errorMessage);
        }
    }

    /**
     * Resume a paused job from savepoint.
     */
    public void resumeJob(String cohortId) {
        resumeJob(cohortId, null);
    }

    /**
     * Resume a paused job from savepoint.
     * @param externalSavepointPath Savepoint path passed from admin service (takes precedence)
     */
    public void resumeJob(String cohortId, String externalSavepointPath) {
        log.info("Resuming job for cohort: {} (external savepoint: {}) (async operation)", cohortId, externalSavepointPath);

        JobState state = jobStates.get(cohortId);
        
        // Send initial status update indicating resume operation started
        if (state != null && state.getFlinkJobId() != null) {
            statusNotifier.notifyStatus(cohortId, "DEPLOYING", state.getFlinkJobId(), null);
        } else {
            statusNotifier.notifyStatus(cohortId, "DEPLOYING", null, null);
        }
        
        // Check if there's already a running job and cancel it first
        if (state != null && state.getFlinkJobId() != null) {
            String existingJobId = state.getFlinkJobId();
            try {
                String jobStatus = flinkClient.getJobStatus(existingJobId);
                if ("RUNNING".equals(jobStatus) || "CREATED".equals(jobStatus)) {
                    log.warn("Found running job {} for cohort {}, canceling before resume", existingJobId, cohortId);
                    flinkClient.cancelJob(existingJobId);
                    // Wait for cancellation to complete
                    Thread.sleep(2000);
                }
            } catch (Exception e) {
                log.warn("Could not check/cancel existing job {}: {}, proceeding with resume", existingJobId, e.getMessage());
            }
        }
        
        // Determine savepoint path: prefer external (persisted) over in-memory state
        String savepointPath = externalSavepointPath;
        if (savepointPath == null || savepointPath.isEmpty()) {
            if (state != null && state.getSavepointPath() != null && !state.getSavepointPath().isEmpty()) {
            savepointPath = state.getSavepointPath();
                log.info("Using savepoint from job state: {} for cohort: {}", savepointPath, cohortId);
            }
        } else {
            log.info("Using external savepoint path: {} for cohort: {}", savepointPath, cohortId);
        }

        if (savepointPath == null || savepointPath.isEmpty()) {
            log.warn("No savepoint found for cohort: {} (external: {}, state savepoint: {}), starting fresh deployment", 
                cohortId, externalSavepointPath, state != null ? state.getSavepointPath() : "null");
            deployJob(cohortId);
            return;
        }
        
        log.info("Resuming cohort {} from savepoint: {} (this will start a NEW job)", cohortId, savepointPath);

        try {
            String jarId = getJarId();
            if (jarId == null) {
                throw new RuntimeException("No Flink JAR available");
            }

            Map<String, String> programArgs = new HashMap<>();
            programArgs.put("cohort-id", cohortId);
            programArgs.put("admin-service-url", adminServiceUrl);
            programArgs.put("kafka-bootstrap-servers", kafkaBootstrapServers);
            programArgs.put("schema-registry-url", schemaRegistryUrl);

            // Try to restore from savepoint if available
            String newFlinkJobId = null;
            if (savepointPath != null && !savepointPath.isEmpty()) {
                try {
                    log.info("Attempting to restore job from savepoint: {} for cohort: {}", savepointPath, cohortId);
                    newFlinkJobId = flinkClient.submitJob(jarId, entryClass, programArgs, savepointPath);
                    log.info("New job {} submitted from savepoint: {} for cohort: {}", newFlinkJobId, savepointPath, cohortId);
                } catch (Exception savepointEx) {
                    // If savepoint restore fails (e.g., savepoint doesn't exist), try fresh start
                    String errorMsg = savepointEx.getMessage();
                    if (errorMsg != null && (errorMsg.contains("Cannot find checkpoint") || 
                                             errorMsg.contains("FileNotFoundException") ||
                                             errorMsg.contains("savepoint") ||
                                             errorMsg.contains("not found"))) {
                        log.warn("Savepoint restore failed for cohort {} (savepoint: {}): {}. Starting fresh instead.", 
                            cohortId, savepointPath, errorMsg);
                        savepointPath = null; // Clear invalid savepoint path
                        // Fall through to fresh start
                    } else {
                        // Re-throw if it's a different error
                        log.error("Failed to restore from savepoint: {}", savepointPath, savepointEx);
                        throw new RuntimeException("Failed to restore from savepoint: " + errorMsg, savepointEx);
                    }
                }
            }
            
            // If no savepoint or savepoint restore failed, start fresh
            if (newFlinkJobId == null) {
                log.info("Starting job fresh for cohort: {} (no valid savepoint available)", cohortId);
                newFlinkJobId = flinkClient.submitJob(jarId, entryClass, programArgs, null);
                log.info("New job {} started fresh (without savepoint) for cohort: {}", newFlinkJobId, cohortId);
            }

            // Verify NEW job is actually running - poll until confirmed
            int maxVerificationAttempts = 15; // 30 seconds total (15 * 2s)
            boolean jobRunning = false;
            
            log.info("Verifying NEW job {} is running after resume from savepoint...", newFlinkJobId);
            
            for (int attempt = 1; attempt <= maxVerificationAttempts; attempt++) {
                try {
                    String jobStatus = flinkClient.getJobStatus(newFlinkJobId);
                    if ("RUNNING".equals(jobStatus)) {
                        log.info("NEW job {} confirmed RUNNING", newFlinkJobId);
                        jobRunning = true;
                        break;
                    } else if ("CREATED".equals(jobStatus) || "INITIALIZING".equals(jobStatus)) {
                        log.debug("NEW job {} still initializing (attempt {}/{}), waiting...", newFlinkJobId, attempt, maxVerificationAttempts);
                        Thread.sleep(2000); // Wait 2 seconds before next check
                    } else if ("FAILED".equals(jobStatus) || "CANCELED".equals(jobStatus)) {
                        log.error("NEW job {} failed or was canceled during resume (status: {})", newFlinkJobId, jobStatus);
                        throw new RuntimeException("New job failed or was canceled during resume: " + jobStatus);
                    } else {
                        // Unknown status, log and continue polling
                        log.debug("NEW job {} in status: {} (attempt {}/{}), waiting...", newFlinkJobId, jobStatus, attempt, maxVerificationAttempts);
                        Thread.sleep(2000);
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new RuntimeException("Interrupted while verifying job resume", e);
                } catch (RuntimeException e) {
                    // Re-throw failures
                    throw e;
                } catch (Exception statusEx) {
                    if (attempt == maxVerificationAttempts) {
                        log.warn("Could not verify NEW job status after {} attempts, assuming running: {}", 
                            maxVerificationAttempts, statusEx.getMessage());
                        jobRunning = true; // Assume running if we can't verify
                    } else {
                        log.debug("Error checking NEW job status (attempt {}/{}): {}, retrying...", 
                            attempt, maxVerificationAttempts, statusEx.getMessage());
                        try {
                            Thread.sleep(2000);
                        } catch (InterruptedException ie) {
                            Thread.currentThread().interrupt();
                            throw new RuntimeException("Interrupted while verifying job resume", ie);
                        }
                    }
                }
            }
            
            if (!jobRunning) {
                log.error("Failed to confirm NEW job {} is running after {} verification attempts", newFlinkJobId, maxVerificationAttempts);
                throw new RuntimeException("Failed to verify new job is running after resume operation");
            }

            // Update state with NEW job ID (old job was stopped during pause)
            // Clear savepoint path since we've successfully resumed from it
            if (state != null) {
                state.setSavepointPath(null); // Clear savepoint after successful resume
            }
            updateState(cohortId, JobState.JobStatus.RUNNING, newFlinkJobId, null);
            statusNotifier.notifyStatus(cohortId, "RUNNING", newFlinkJobId, null);

            String oldJobId = state != null && state.getFlinkJobId() != null && !state.getFlinkJobId().equals(newFlinkJobId) 
                ? state.getFlinkJobId() : "N/A";
            log.info("NEW job {} resumed and verified RUNNING for cohort: {} (restored from savepoint: {}, old job {} was stopped during pause)", 
                newFlinkJobId, cohortId, savepointPath, oldJobId);

        } catch (Exception e) {
            log.error("Failed to resume job for cohort: {}", cohortId, e);
            String errorMessage = e.getMessage() != null ? e.getMessage() : "Unknown error during job resume";
            updateState(cohortId, JobState.JobStatus.FAILED, null, errorMessage);
            statusNotifier.notifyStatus(cohortId, "FAILED", null, null, errorMessage);
        }
    }

    /**
     * Delete/cancel a job.
     */
    public void deleteJob(String cohortId) {
        log.info("Deleting job for cohort: {}", cohortId);

        JobState state = jobStates.get(cohortId);
        if (state != null && state.getFlinkJobId() != null) {
            try {
                String status = flinkClient.getJobStatus(state.getFlinkJobId());
                if ("RUNNING".equals(status) || "CREATED".equals(status)) {
                    flinkClient.cancelJob(state.getFlinkJobId());
                }
            } catch (Exception e) {
                log.warn("Error canceling job during delete: {}", e.getMessage());
            }
        }

        updateState(cohortId, JobState.JobStatus.DELETED, null, null);
        statusNotifier.notifyStatus(cohortId, "DELETED");
        jobStates.remove(cohortId);

        log.info("Job deleted for cohort: {}", cohortId);
    }

    /**
     * Get current job state.
     */
    public JobState getJobState(String cohortId) {
        JobState state = jobStates.get(cohortId);
        
        // Refresh status from Flink if we have a job ID
        if (state != null && state.getFlinkJobId() != null) {
            try {
                String flinkStatus = flinkClient.getJobStatus(state.getFlinkJobId());
                state.setFlinkStatus(flinkStatus);
            } catch (Exception e) {
                // Ignore
            }
        }
        
        return state;
    }

    /**
     * Get all job states (for polling).
     * Returns a copy to avoid concurrent modification issues.
     */
    public Map<String, JobState> getAllJobStates() {
        return new HashMap<>(jobStates);
    }

    /**
     * Update job status from polling.
     * Called by JobStatusPoller when status changes are detected.
     */
    public void updateJobStatusFromPoll(String cohortId, JobState.JobStatus newStatus, String flinkStatus) {
        JobState state = jobStates.get(cohortId);
        if (state == null) {
            log.warn("Cannot update status for unknown cohort: {}", cohortId);
            return;
        }

        JobState.JobStatus oldStatus = state.getStatus();
        
        // Only update if status actually changed
        if (oldStatus == newStatus) {
            state.setFlinkStatus(flinkStatus);
            return;
        }

        log.info("Updating job status from poll: cohort={}, {} -> {} (Flink: {})", 
            cohortId, oldStatus, newStatus, flinkStatus);

        state.setStatus(newStatus);
        state.setFlinkStatus(flinkStatus);
        state.setLastUpdated(Instant.now());

        // Set error message for failed jobs
        if (newStatus == JobState.JobStatus.FAILED && state.getErrorMessage() == null) {
            state.setErrorMessage("Job status changed to FAILED (detected via polling)");
        }

        // Notify via Kafka
        String flinkJobId = state.getFlinkJobId();
        String savepointPath = state.getSavepointPath();
        String errorMessage = state.getErrorMessage();

        statusNotifier.notifyStatus(cohortId, newStatus.name(), flinkJobId, savepointPath, errorMessage);
    }

    /**
     * Upload a JAR file to Flink.
     */
    public String uploadJar(String jarPath) {
        String jarId = flinkClient.uploadJar(jarPath);
        this.defaultJarId = jarId;
        return jarId;
    }

    private String getJarId() {
        if (defaultJarId != null && !defaultJarId.isEmpty()) {
            return defaultJarId;
        }

        // Find existing JAR
        var jars = flinkClient.listJars();
        if (!jars.isEmpty()) {
            return jars.get(0);
        }

        return null;
    }

    private void updateState(String cohortId, JobState.JobStatus status,
                              String flinkJobId, String error) {
        JobState state = jobStates.computeIfAbsent(cohortId, k -> new JobState());
        state.setCohortId(cohortId);
        state.setStatus(status);
        state.setLastUpdated(Instant.now());

        if (flinkJobId != null) {
            state.setFlinkJobId(flinkJobId);
        }
        if (error != null) {
            state.setErrorMessage(error);
        }
    }
}
