package com.cred.cohort.common.exception;

import com.cred.cohort.common.dto.ErrorResponse;
import lombok.Getter;

import java.util.List;

@Getter
public class ValidationException extends CohortEngineException {

    private final List<ErrorResponse.FieldError> fieldErrors;

    public ValidationException(List<ErrorResponse.FieldError> fieldErrors) {
        super("VALIDATION_FAILED", "One or more validation errors occurred");
        this.fieldErrors = fieldErrors;
    }

    public ValidationException(String field, String code, String message) {
        super("VALIDATION_FAILED", message);
        this.fieldErrors = List.of(
            ErrorResponse.FieldError.builder()
                .field(field)
                .code(code)
                .message(message)
                .build()
        );
    }
}

