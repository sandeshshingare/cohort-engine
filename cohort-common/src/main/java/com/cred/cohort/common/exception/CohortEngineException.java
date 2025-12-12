package com.cred.cohort.common.exception;

public class CohortEngineException extends RuntimeException {

    private final String errorCode;

    public CohortEngineException(String errorCode, String message) {
        super(message);
        this.errorCode = errorCode;
    }

    public CohortEngineException(String errorCode, String message, Throwable cause) {
        super(message, cause);
        this.errorCode = errorCode;
    }

    public String getErrorCode() {
        return errorCode;
    }
}

