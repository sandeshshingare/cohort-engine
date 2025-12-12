package com.cred.cohort.orchestrator.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class JobState {

    private String cohortId;
    private String flinkJobId;
    private JobStatus status;
    private String flinkStatus;
    private String savepointPath;
    private String errorMessage;
    private Instant lastUpdated;

    public enum JobStatus {
        PENDING,
        DEPLOYING,
        RUNNING,
        PAUSED,
        FAILED,
        DELETED
    }
}
