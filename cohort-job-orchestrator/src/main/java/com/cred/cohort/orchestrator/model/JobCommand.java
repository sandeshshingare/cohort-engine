package com.cred.cohort.orchestrator.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Map;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class JobCommand {

    private String cohortId;
    private CommandType command;
    private long timestamp;
    private Map<String, Object> params;

    public enum CommandType {
        DEPLOY,
        PAUSE,
        RESUME,
        DELETE
    }
}

