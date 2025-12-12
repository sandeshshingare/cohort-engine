package com.cred.cohort.admin.controller;

import com.cred.cohort.common.dto.ErrorResponse;
import com.cred.cohort.common.exception.CohortNotFoundException;
import com.cred.cohort.common.exception.ValidationException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.util.stream.Collectors;

@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(ValidationException.class)
    public ResponseEntity<ErrorResponse> handleValidation(ValidationException ex) {
        log.warn("Validation error: {}", ex.getMessage());
        return ResponseEntity.badRequest().body(
            ErrorResponse.builder()
                .error("VALIDATION_FAILED")
                .message(ex.getMessage())
                .details(ex.getFieldErrors())
                .build()
        );
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleMethodArgumentNotValid(MethodArgumentNotValidException ex) {
        var fieldErrors = ex.getBindingResult().getFieldErrors().stream()
            .map(fe -> ErrorResponse.FieldError.builder()
                .field(fe.getField())
                .code("INVALID_VALUE")
                .message(fe.getDefaultMessage())
                .build())
            .collect(Collectors.toList());

        return ResponseEntity.badRequest().body(
            ErrorResponse.builder()
                .error("VALIDATION_FAILED")
                .message("Request validation failed")
                .details(fieldErrors)
                .build()
        );
    }

    @ExceptionHandler(CohortNotFoundException.class)
    public ResponseEntity<ErrorResponse> handleNotFound(CohortNotFoundException ex) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(
            ErrorResponse.builder()
                .error(ex.getErrorCode())
                .message(ex.getMessage())
                .build()
        );
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ErrorResponse> handleHttpMessageNotReadable(HttpMessageNotReadableException ex) {
        log.warn("Invalid request body: {}", ex.getMessage());
        return ResponseEntity.badRequest().body(
            ErrorResponse.builder()
                .error("INVALID_REQUEST")
                .message("Invalid request body format")
                .build()
        );
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ErrorResponse> handleMethodArgumentTypeMismatch(MethodArgumentTypeMismatchException ex) {
        log.warn("Invalid argument type: {}", ex.getMessage());
        return ResponseEntity.badRequest().body(
            ErrorResponse.builder()
                .error("INVALID_ARGUMENT")
                .message("Invalid argument format: " + ex.getName())
                .build()
        );
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<ErrorResponse> handleHttpMediaTypeNotSupported(HttpMediaTypeNotSupportedException ex) {
        log.warn("Unsupported media type: {}", ex.getContentType());
        return ResponseEntity.status(HttpStatus.UNSUPPORTED_MEDIA_TYPE).body(
            ErrorResponse.builder()
                .error("UNSUPPORTED_MEDIA_TYPE")
                .message("Content-Type not supported")
                .build()
        );
    }

    @ExceptionHandler(RuntimeException.class)
    public ResponseEntity<ErrorResponse> handleRuntimeException(RuntimeException ex) {
        log.error("Runtime error: {}", ex.getMessage(), ex);
        // Check if it's a deployment error that should be shown to user
        String message = ex.getMessage();
        if (message != null && (message.toLowerCase().contains("deployment") || 
                                message.toLowerCase().contains("flink") || 
                                message.toLowerCase().contains("job") ||
                                message.toLowerCase().contains("failed to fetch"))) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(
                ErrorResponse.builder()
                    .error("DEPLOYMENT_ERROR")
                    .message(message)
                    .build()
            );
        }
        // Fall through to generic handler
        return handleGeneric(ex);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleGeneric(Exception ex) {
        log.error("Unexpected error", ex);
        String message = ex.getMessage();
        if (message == null || message.isEmpty()) {
            message = "An unexpected error occurred";
        }
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(
            ErrorResponse.builder()
                .error("INTERNAL_ERROR")
                .message(message)
                .build()
        );
    }
}

