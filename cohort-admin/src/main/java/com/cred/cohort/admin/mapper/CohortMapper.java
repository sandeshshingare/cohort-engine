package com.cred.cohort.admin.mapper;

import com.cred.cohort.admin.entity.CohortEntity;
import com.cred.cohort.admin.entity.JobDeploymentEntity;
import com.cred.cohort.admin.repository.JobDeploymentRepository;
import com.cred.cohort.common.dto.CohortResponse;
import com.cred.cohort.common.model.Rule;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class CohortMapper {

    private final ObjectMapper objectMapper;
    private final JobDeploymentRepository jobDeploymentRepository;

    public CohortResponse toResponse(CohortEntity entity) {
        Rule rule = null;
        try {
            rule = objectMapper.readValue(entity.getRule(), Rule.class);
        } catch (JsonProcessingException e) {
            log.warn("Failed to parse rule for cohort: {}", entity.getId(), e);
        }

        // Fetch error message from latest job deployment if available
        String errorMessage = jobDeploymentRepository.findTopByCohortIdOrderByCreatedAtDesc(entity.getId())
                .map(JobDeploymentEntity::getErrorMessage)
                .orElse(null);

        return CohortResponse.builder()
                .id(entity.getId())
                .name(entity.getName())
                .description(entity.getDescription())
                .rule(rule)
                .ttlSeconds(entity.getTtlSeconds())
                .status(entity.getStatus())
                .createdAt(entity.getCreatedAt())
                .createdBy(entity.getCreatedBy())
                .errorMessage(errorMessage)
                .build();
    }
}

