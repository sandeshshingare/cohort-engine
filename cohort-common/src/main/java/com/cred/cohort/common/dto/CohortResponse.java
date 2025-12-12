package com.cred.cohort.common.dto;

import com.cred.cohort.common.model.CohortStatus;
import com.cred.cohort.common.model.Rule;
import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
public class CohortResponse {

    private UUID id;
    private String name;
    private String description;
    private Rule rule;
    private Integer ttlSeconds;
    private CohortStatus status;
    private Instant createdAt;
    private String createdBy;
    private String errorMessage;
}

