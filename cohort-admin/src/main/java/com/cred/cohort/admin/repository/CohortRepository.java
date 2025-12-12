package com.cred.cohort.admin.repository;

import com.cred.cohort.admin.entity.CohortEntity;
import com.cred.cohort.common.model.CohortStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface CohortRepository extends JpaRepository<CohortEntity, UUID> {

    Optional<CohortEntity> findByName(String name);

    boolean existsByName(String name);

    List<CohortEntity> findByStatus(CohortStatus status);

    List<CohortEntity> findByStatusIn(List<CohortStatus> statuses);
}

