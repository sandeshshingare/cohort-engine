package com.cred.cohort.common.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
public class MembershipResponse {

    private String userId;
    private List<CohortMembership> cohorts;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class CohortMembership {
        private String cohortId;
        private Long expiresAt;
    }
}

