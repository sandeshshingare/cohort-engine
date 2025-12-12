package com.cred.cohort.common.model;

import com.fasterxml.jackson.annotation.JsonValue;

public enum CompareOp {
    GTE(">="),
    GT(">"),
    EQ("="),
    LT("<"),
    LTE("<=");

    private final String symbol;

    CompareOp(String symbol) {
        this.symbol = symbol;
    }

    @JsonValue
    public String getSymbol() {
        return symbol;
    }

    public String toSql() {
        return symbol;
    }
}

