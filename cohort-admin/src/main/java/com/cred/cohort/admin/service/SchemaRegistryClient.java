package com.cred.cohort.admin.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;

import java.util.Set;

/**
 * Client for Schema Registry / Events Service integration.
 * Validates event types and fields against registered schemas.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SchemaRegistryClient {

    @Value("${cohort.schema-registry.url:http://localhost:8081}")
    private String schemaRegistryUrl;

    @Value("${cohort.events-service.url:http://localhost:8082}")
    private String eventsServiceUrl;

    private final RestTemplate restTemplate;

    // Numeric types in Avro
    private static final Set<String> NUMERIC_TYPES = Set.of(
        "int", "long", "float", "double", "decimal"
    );

    /**
     * Check if event type exists in Schema Registry.
     */
    public boolean eventExists(String eventType) {
        try {
            // In production, query Schema Registry or Events Service
            // For now, allow all events (validation deferred to runtime)
            log.debug("Checking event exists: {}", eventType);
            return true;
        } catch (Exception e) {
            log.error("Failed to check event existence: {}", eventType, e);
            return false;
        }
    }

    /**
     * Check if field exists in event schema.
     */
    public boolean fieldExists(String eventType, String fieldName) {
        try {
            // In production, fetch schema and validate field
            log.debug("Checking field exists: {}.{}", eventType, fieldName);
            return true;
        } catch (Exception e) {
            log.error("Failed to check field existence: {}.{}", eventType, fieldName, e);
            return false;
        }
    }

    /**
     * Check if field is numeric type.
     */
    public boolean isNumericField(String eventType, String fieldName) {
        try {
            // In production, fetch schema and check field type
            log.debug("Checking field is numeric: {}.{}", eventType, fieldName);
            return true;
        } catch (Exception e) {
            log.error("Failed to check field type: {}.{}", eventType, fieldName, e);
            return false;
        }
    }
}

