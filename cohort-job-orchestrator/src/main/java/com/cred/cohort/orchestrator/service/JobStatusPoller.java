package com.cred.cohort.orchestrator.service;

import com.cred.cohort.orchestrator.model.JobState;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Polls Flink cluster for job status changes and updates local state.
 * Detects external status changes (e.g., job failures, cancellations).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class JobStatusPoller {

    private final FlinkJobManager flinkJobManager;
    private final FlinkRestClient flinkClient;

    @Value("${cohort.job-status.poll-interval-ms:30000}")
    private long pollIntervalMs;

    @Value("${cohort.job-status.poll-enabled:true}")
    private boolean pollEnabled;

    /**
     * Poll Flink for status changes on all tracked jobs.
     * Runs every configured interval (default: 30 seconds).
     */
    @Scheduled(fixedDelayString = "${cohort.job-status.poll-interval-ms:30000}")
    public void pollJobStatuses() {
        if (!pollEnabled) {
            log.debug("Job status polling is disabled");
            return;
        }

        try {
            Map<String, JobState> allJobs = flinkJobManager.getAllJobStates();
            if (allJobs.isEmpty()) {
                log.debug("No jobs to poll");
                return;
            }

            log.debug("Polling status for {} jobs", allJobs.size());
            int statusChanges = 0;

            for (JobState state : allJobs.values()) {
                // Only poll jobs that have a Flink job ID
                if (state.getFlinkJobId() == null) {
                    continue;
                }

                // Skip jobs in terminal states (DELETED, FAILED)
                // Note: PAUSED jobs are still polled to detect external changes
                if (isTerminalState(state.getStatus())) {
                    continue;
                }

                try {
                    String currentFlinkStatus = flinkClient.getJobStatus(state.getFlinkJobId());
                    
                    // Check if status has changed
                    if (!currentFlinkStatus.equals(state.getFlinkStatus())) {
                        log.info("Status change detected for cohort {}: {} -> {} (Flink: {})", 
                            state.getCohortId(), 
                            state.getStatus(), 
                            mapFlinkStatusToJobStatus(currentFlinkStatus, state),
                            currentFlinkStatus);

                        // Update state and notify
                        JobState.JobStatus newStatus = mapFlinkStatusToJobStatus(currentFlinkStatus, state);
                        flinkJobManager.updateJobStatusFromPoll(
                            state.getCohortId(), 
                            newStatus, 
                            currentFlinkStatus
                        );
                        statusChanges++;
                    } else {
                        // Update flinkStatus even if no change (keeps it fresh)
                        state.setFlinkStatus(currentFlinkStatus);
                    }
                } catch (Exception e) {
                    // If job not found in Flink, it may have been cancelled externally
                    if (e.getMessage() != null && 
                        (e.getMessage().contains("404") || 
                         e.getMessage().contains("not found") ||
                         e.getMessage().contains("does not exist"))) {
                        log.warn("Job {} not found in Flink cluster, marking as FAILED", 
                            state.getFlinkJobId());
                        flinkJobManager.updateJobStatusFromPoll(
                            state.getCohortId(),
                            JobState.JobStatus.FAILED,
                            "NOT_FOUND"
                        );
                        statusChanges++;
                    } else {
                        log.debug("Failed to poll status for job {}: {}", 
                            state.getFlinkJobId(), e.getMessage());
                    }
                }
            }

            if (statusChanges > 0) {
                log.info("Polling completed: {} status changes detected", statusChanges);
            }
        } catch (Exception e) {
            log.error("Error during job status polling", e);
        }
    }

    /**
     * Map Flink job status to our JobStatus enum.
     * @param flinkStatus The status from Flink cluster
     * @param currentState Current job state (used to check if job was paused)
     */
    private JobState.JobStatus mapFlinkStatusToJobStatus(String flinkStatus, JobState currentState) {
        if (flinkStatus == null) {
            return JobState.JobStatus.FAILED;
        }

        return switch (flinkStatus.toUpperCase()) {
            case "CREATED", "INITIALIZING" -> JobState.JobStatus.DEPLOYING;
            case "RUNNING" -> JobState.JobStatus.RUNNING;
            case "FINISHED", "CANCELED", "CANCELLED" -> {
                // If we have a savepoint path and status was PAUSED, keep it as PAUSED
                // Otherwise, it's likely a failure or deletion
                if (currentState.getStatus() == JobState.JobStatus.PAUSED && 
                    currentState.getSavepointPath() != null) {
                    yield JobState.JobStatus.PAUSED;
                }
                // If status was already DELETED, keep it as DELETED
                if (currentState.getStatus() == JobState.JobStatus.DELETED) {
                    yield JobState.JobStatus.DELETED;
                }
                // Otherwise, treat as failure
                yield JobState.JobStatus.FAILED;
            }
            case "FAILING", "FAILED", "RESTARTING", "SUSPENDED" -> JobState.JobStatus.FAILED;
            default -> {
                log.warn("Unknown Flink status: {}, defaulting to FAILED", flinkStatus);
                yield JobState.JobStatus.FAILED;
            }
        };
    }

    /**
     * Check if a job status is terminal (no further changes expected).
     */
    private boolean isTerminalState(JobState.JobStatus status) {
        return status == JobState.JobStatus.DELETED || 
               status == JobState.JobStatus.FAILED;
    }
}

