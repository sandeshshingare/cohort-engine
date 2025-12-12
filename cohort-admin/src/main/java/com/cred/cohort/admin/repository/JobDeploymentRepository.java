package com.cred.cohort.admin.repository;

import com.cred.cohort.admin.entity.JobDeploymentEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface JobDeploymentRepository extends JpaRepository<JobDeploymentEntity, UUID> {

    Optional<JobDeploymentEntity> findTopByCohortIdOrderByCreatedAtDesc(UUID cohortId);

    List<JobDeploymentEntity> findByCohortId(UUID cohortId);
}

