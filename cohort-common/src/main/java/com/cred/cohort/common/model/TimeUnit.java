package com.cred.cohort.common.model;

import com.fasterxml.jackson.annotation.JsonValue;

public enum TimeUnit {
    SECONDS("seconds", 1000L),
    MINUTES("minutes", 60_000L),
    HOURS("hours", 3_600_000L),
    DAYS("days", 86_400_000L);

    private final String value;
    private final long millis;

    TimeUnit(String value, long millis) {
        this.value = value;
        this.millis = millis;
    }

    @JsonValue
    public String getValue() {
        return value;
    }

    public long toMillis(int size) {
        return size * millis;
    }
}

