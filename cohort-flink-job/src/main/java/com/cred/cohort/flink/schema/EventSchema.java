package com.cred.cohort.flink.schema;

import lombok.AllArgsConstructor;
import lombok.Data;

import java.util.List;
import java.util.Optional;

/**
 * Represents an event schema with its fields and types.
 */
@Data
@AllArgsConstructor
public class EventSchema {

    private String name;
    private List<Field> fields;

    @Data
    @AllArgsConstructor
    public static class Field {
        private String name;
        private String flinkType;
    }

    /**
     * Check if schema has a specific field.
     */
    public boolean hasField(String fieldName) {
        return fields.stream()
                .anyMatch(f -> f.getName().equals(fieldName));
    }

    /**
     * Get field by name.
     */
    public Optional<Field> getField(String fieldName) {
        return fields.stream()
                .filter(f -> f.getName().equals(fieldName))
                .findFirst();
    }

    /**
     * Generate Flink SQL column definitions.
     * Escapes column names with backticks to avoid reserved keyword conflicts.
     * Ensures event_time is always BIGINT (epoch milliseconds) for TO_TIMESTAMP_LTZ conversion.
     */
    public String toFlinkColumns() {
        StringBuilder sb = new StringBuilder();
        
        for (int i = 0; i < fields.size(); i++) {
            Field field = fields.get(i);
            String escapedName = escapeColumnName(field.getName());
            String flinkType = field.getFlinkType();
            
            // Force event_time to be BIGINT (epoch milliseconds) regardless of schema type
            // This is required for TO_TIMESTAMP_LTZ(event_time, 3) to work correctly
            if ("event_time".equals(field.getName())) {
                flinkType = "BIGINT";
            }
            
            sb.append("    ").append(escapedName).append(" ").append(flinkType);
            if (i < fields.size() - 1) {
                sb.append(",\n");
            }
        }
        
        return sb.toString();
    }

    /**
     * Escape column name with backticks if needed to avoid reserved keyword conflicts.
     */
    private String escapeColumnName(String name) {
        // Always escape with backticks to be safe
        return "`" + name + "`";
    }

    /**
     * Check if schema has required base fields for cohort processing.
     */
    public boolean hasRequiredFields() {
        return hasField("event_id") && hasField("user_id") && hasField("event_time");
    }
}

