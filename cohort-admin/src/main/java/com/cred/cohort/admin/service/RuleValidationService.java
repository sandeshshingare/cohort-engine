package com.cred.cohort.admin.service;

import com.cred.cohort.admin.metrics.AdminMetrics;
import com.cred.cohort.common.dto.ErrorResponse;
import com.cred.cohort.common.exception.ValidationException;
import com.cred.cohort.common.model.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class RuleValidationService {

    private final SchemaRegistryClient schemaRegistryClient;
    private final AdminMetrics metrics;

    public void validate(Rule rule) {
        List<ErrorResponse.FieldError> errors = new ArrayList<>();

        validateWindow(rule.getWindow(), errors);
        validateGroups(rule.getGroups(), errors);

        if (!errors.isEmpty()) {
            // Record validation errors with error codes
            errors.forEach(error -> metrics.recordValidationError(error.getCode()));
            throw new ValidationException(errors);
        }
    }

    private void validateWindow(Window window, List<ErrorResponse.FieldError> errors) {
        if (window == null) {
            errors.add(fieldError("rule.window", "MISSING_WINDOW", "Window is required"));
            return;
        }

        if (window.getType() == null) {
            errors.add(fieldError("rule.window.type", "INVALID_WINDOW_TYPE", "Window type is required"));
        }

        if (window.getSize() <= 0) {
            errors.add(fieldError("rule.window.size", "INVALID_WINDOW_SIZE", "Window size must be positive"));
        }

        if (window.getType() == WindowType.SLIDING) {
            if (window.getSlide() == null) {
                errors.add(fieldError("rule.window.slide", "MISSING_SLIDE", 
                    "Slide is required for sliding windows"));
            } else if (window.getSlide() > window.getSize()) {
                errors.add(fieldError("rule.window.slide", "SLIDE_EXCEEDS_WINDOW", 
                    "Slide cannot exceed window size"));
            }
        }
    }

    private void validateGroups(List<EventGroup> groups, List<ErrorResponse.FieldError> errors) {
        if (groups == null || groups.isEmpty()) {
            errors.add(fieldError("rule.groups", "EMPTY_GROUPS", "At least one event group is required"));
            return;
        }

        if (groups.size() > 10) {
            errors.add(fieldError("rule.groups", "TOO_MANY_GROUPS", "Maximum 10 event groups allowed"));
        }

        for (int i = 0; i < groups.size(); i++) {
            validateGroup(groups.get(i), "rule.groups[" + i + "]", errors);
        }
    }

    private void validateGroup(EventGroup group, String path, List<ErrorResponse.FieldError> errors) {
        if (group.getEvent() == null || group.getEvent().isBlank()) {
            errors.add(fieldError(path + ".event", "MISSING_EVENT", "Event type is required"));
            return;
        }

        if (!schemaRegistryClient.eventExists(group.getEvent())) {
            errors.add(fieldError(path + ".event", "UNKNOWN_EVENT", 
                "Event not found in Schema Registry: " + group.getEvent()));
        }

        validateFilters(group.getFilter(), group.getEvent(), path, errors);
        validateConditions(group.getHaving(), group.getEvent(), path, errors);
    }

    private void validateFilters(List<Filter> filters, String event, String path, 
                                  List<ErrorResponse.FieldError> errors) {
        if (filters == null) return;

        for (int i = 0; i < filters.size(); i++) {
            Filter filter = filters.get(i);
            String filterPath = path + ".filter[" + i + "]";

            if (filter.getField() == null || filter.getField().isBlank()) {
                errors.add(fieldError(filterPath + ".field", "MISSING_FIELD", "Filter field is required"));
                continue;
            }

            if (!schemaRegistryClient.fieldExists(event, filter.getField())) {
                errors.add(fieldError(filterPath + ".field", "UNKNOWN_FIELD", 
                    "Field not found: " + filter.getField()));
            }
        }
    }

    private void validateConditions(List<Condition> conditions, String event, String path, 
                                     List<ErrorResponse.FieldError> errors) {
        if (conditions == null || conditions.isEmpty()) {
            errors.add(fieldError(path + ".having", "EMPTY_HAVING", 
                "At least one having condition is required"));
            return;
        }

        if (conditions.size() > 5) {
            errors.add(fieldError(path + ".having", "TOO_MANY_CONDITIONS", 
                "Maximum 5 having conditions per group"));
        }

        for (int i = 0; i < conditions.size(); i++) {
            Condition condition = conditions.get(i);
            String condPath = path + ".having[" + i + "]";

            if (condition.getFn() == null) {
                errors.add(fieldError(condPath + ".fn", "MISSING_FUNCTION", 
                    "Aggregate function is required"));
                continue;
            }

            if (condition.getFn().requiresField()) {
                if (condition.getField() == null || condition.getField().isBlank()) {
                    errors.add(fieldError(condPath + ".field", "MISSING_FIELD", 
                        "Field required for " + condition.getFn().getValue() + " aggregate"));
                    continue;
                }

                if (!schemaRegistryClient.fieldExists(event, condition.getField())) {
                    errors.add(fieldError(condPath + ".field", "UNKNOWN_FIELD", 
                        "Field not found: " + condition.getField()));
                }

                if (!schemaRegistryClient.isNumericField(event, condition.getField())) {
                    errors.add(fieldError(condPath + ".field", "TYPE_MISMATCH", 
                        "Field must be numeric for " + condition.getFn().getValue()));
                }
            }
        }
    }

    private ErrorResponse.FieldError fieldError(String field, String code, String message) {
        return ErrorResponse.FieldError.builder()
                .field(field)
                .code(code)
                .message(message)
                .build();
    }
}

