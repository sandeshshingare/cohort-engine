package com.cred.cohort.common.event;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
public class MembershipEvent {

    private String userId;
    private String cohortId;
    private long eventTimestamp;
    private Integer ttlSeconds;

    public long getExpiryTimestamp() {
        if (ttlSeconds == null) {
            return Long.MAX_VALUE;
        }
        return eventTimestamp + (ttlSeconds * 1000L);
    }
}

