package com.cred.cohort.admin.event;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

/**
 * Domain event published when a cohort is successfully created and persisted.
 * This triggers async job deployment in a separate transaction.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class CohortCreatedEvent {
    private UUID cohortId;
    private String cohortName;
    private Instant timestamp;
    private String createdBy;
}

