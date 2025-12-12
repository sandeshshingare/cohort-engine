package com.cred.cohort.common.model;

import com.fasterxml.jackson.annotation.JsonValue;

public enum WindowType {
    TUMBLING("tumbling"),
    SLIDING("sliding"),
    SESSION("session");

    private final String value;

    WindowType(String value) {
        this.value = value;
    }

    @JsonValue
    public String getValue() {
        return value;
    }
}

