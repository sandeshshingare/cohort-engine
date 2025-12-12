package com.cred.cohort.admin.entity;

import com.cred.cohort.common.model.CohortStatus;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "job_deployments")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class JobDeploymentEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "cohort_id", nullable = false)
    private UUID cohortId;

    @Column(name = "flink_job_id", length = 64)
    private String flinkJobId;

    @Column(name = "savepoint_path", columnDefinition = "TEXT")
    private String savepointPath;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private CohortStatus status;

    @Column(name = "error_message", columnDefinition = "TEXT")
    private String errorMessage;

    @Column(name = "created_at", nullable = false, updatable = false)
    @Builder.Default
    private Instant createdAt = Instant.now();
}

