package com.cred.cohort.common.model;

import com.fasterxml.jackson.annotation.JsonValue;

public enum MatchType {
    ALL("all"),
    ANY("any");

    private final String value;

    MatchType(String value) {
        this.value = value;
    }

    @JsonValue
    public String getValue() {
        return value;
    }
}

