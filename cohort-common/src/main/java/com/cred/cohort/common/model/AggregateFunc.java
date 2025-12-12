package com.cred.cohort.common.model;

import com.fasterxml.jackson.annotation.JsonValue;

public enum AggregateFunc {
    COUNT("count", false),
    SUM("sum", true),
    AVG("avg", true),
    MIN("min", true),
    MAX("max", true);

    private final String value;
    private final boolean requiresField;

    AggregateFunc(String value, boolean requiresField) {
        this.value = value;
        this.requiresField = requiresField;
    }

    @JsonValue
    public String getValue() {
        return value;
    }

    public boolean requiresField() {
        return requiresField;
    }

    public String toSql(String field) {
        return switch (this) {
            case COUNT -> "COUNT(*)";
            case SUM -> "SUM(" + field + ")";
            case AVG -> "AVG(" + field + ")";
            case MIN -> "MIN(" + field + ")";
            case MAX -> "MAX(" + field + ")";
        };
    }
}

