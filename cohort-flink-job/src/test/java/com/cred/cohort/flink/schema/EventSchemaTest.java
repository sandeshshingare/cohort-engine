package com.cred.cohort.flink.schema;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Functional tests for EventSchema class.
 * Tests schema field management, Flink column generation, and validation.
 */
@DisplayName("EventSchema Functional Tests")
class EventSchemaTest {

    @Nested
    @DisplayName("Field Management Tests")
    class FieldManagementTests {

        @Test
        @DisplayName("Should check if field exists")
        void testHasField() {
            EventSchema schema = new EventSchema("TestEvent", List.of(
                    new EventSchema.Field("event_id", "STRING"),
                    new EventSchema.Field("user_id", "STRING"),
                    new EventSchema.Field("amount", "DECIMAL(15, 2)")
            ));

            assertTrue(schema.hasField("event_id"), "Should find event_id");
            assertTrue(schema.hasField("user_id"), "Should find user_id");
            assertTrue(schema.hasField("amount"), "Should find amount");
            assertFalse(schema.hasField("nonexistent"), "Should not find nonexistent field");
        }

        @Test
        @DisplayName("Should get field by name")
        void testGetField() {
            EventSchema schema = new EventSchema("TestEvent", List.of(
                    new EventSchema.Field("event_id", "STRING"),
                    new EventSchema.Field("amount", "DECIMAL(15, 2)")
            ));

            assertTrue(schema.getField("event_id").isPresent(), "Should get event_id");
            assertEquals("STRING", schema.getField("event_id").get().getFlinkType(), 
                    "Should have correct type");
            assertTrue(schema.getField("nonexistent").isEmpty(), "Should return empty for nonexistent");
        }

        @Test
        @DisplayName("Should check required fields")
        void testHasRequiredFields() {
            EventSchema completeSchema = new EventSchema("TestEvent", List.of(
                    new EventSchema.Field("event_id", "STRING"),
                    new EventSchema.Field("user_id", "STRING"),
                    new EventSchema.Field("event_time", "BIGINT")
            ));

            assertTrue(completeSchema.hasRequiredFields(), "Should have all required fields");

            EventSchema incompleteSchema = new EventSchema("TestEvent", List.of(
                    new EventSchema.Field("event_id", "STRING"),
                    new EventSchema.Field("user_id", "STRING")
            ));

            assertFalse(incompleteSchema.hasRequiredFields(), "Should not have all required fields");
        }
    }

    @Nested
    @DisplayName("Flink Column Generation Tests")
    class FlinkColumnGenerationTests {

        @Test
        @DisplayName("Should generate Flink columns with proper formatting")
        void testColumnGeneration() {
            EventSchema schema = new EventSchema("TestEvent", List.of(
                    new EventSchema.Field("event_id", "STRING"),
                    new EventSchema.Field("user_id", "STRING"),
                    new EventSchema.Field("amount", "DECIMAL(15, 2)")
            ));

            String columns = schema.toFlinkColumns();
            assertTrue(columns.contains("`event_id` STRING"), "Should have event_id");
            assertTrue(columns.contains("`user_id` STRING"), "Should have user_id");
            assertTrue(columns.contains("`amount` DECIMAL(15, 2)"), "Should have amount");
        }

        @Test
        @DisplayName("Should escape column names with backticks")
        void testColumnNameEscaping() {
            EventSchema schema = new EventSchema("TestEvent", List.of(
                    new EventSchema.Field("event_id", "STRING"),
                    new EventSchema.Field("user_id", "STRING")
            ));

            String columns = schema.toFlinkColumns();
            assertTrue(columns.contains("`event_id`"), "Should escape event_id");
            assertTrue(columns.contains("`user_id`"), "Should escape user_id");
        }

        @Test
        @DisplayName("Should convert event_time to BIGINT regardless of schema type")
        void testEventTimeConversion() {
            // Test with TIMESTAMP type
            EventSchema schema1 = new EventSchema("TestEvent", List.of(
                    new EventSchema.Field("event_id", "STRING"),
                    new EventSchema.Field("user_id", "STRING"),
                    new EventSchema.Field("event_time", "TIMESTAMP(3)")
            ));

            String columns1 = schema1.toFlinkColumns();
            assertTrue(columns1.contains("`event_time` BIGINT"), 
                    "Should convert TIMESTAMP to BIGINT");

            // Test with LONG type
            EventSchema schema2 = new EventSchema("TestEvent", List.of(
                    new EventSchema.Field("event_id", "STRING"),
                    new EventSchema.Field("user_id", "STRING"),
                    new EventSchema.Field("event_time", "LONG")
            ));

            String columns2 = schema2.toFlinkColumns();
            assertTrue(columns2.contains("`event_time` BIGINT"), 
                    "Should convert LONG to BIGINT");
        }

        @Test
        @DisplayName("Should handle all Flink data types")
        void testAllDataTypes() {
            EventSchema schema = new EventSchema("TestEvent", List.of(
                    new EventSchema.Field("string_field", "STRING"),
                    new EventSchema.Field("int_field", "INT"),
                    new EventSchema.Field("bigint_field", "BIGINT"),
                    new EventSchema.Field("float_field", "FLOAT"),
                    new EventSchema.Field("double_field", "DOUBLE"),
                    new EventSchema.Field("boolean_field", "BOOLEAN"),
                    new EventSchema.Field("decimal_field", "DECIMAL(15, 2)"),
                    new EventSchema.Field("date_field", "DATE"),
                    new EventSchema.Field("time_field", "TIME")
            ));

            String columns = schema.toFlinkColumns();
            assertTrue(columns.contains("STRING"), "Should handle STRING");
            assertTrue(columns.contains("INT"), "Should handle INT");
            assertTrue(columns.contains("BIGINT"), "Should handle BIGINT");
            assertTrue(columns.contains("FLOAT"), "Should handle FLOAT");
            assertTrue(columns.contains("DOUBLE"), "Should handle DOUBLE");
            assertTrue(columns.contains("BOOLEAN"), "Should handle BOOLEAN");
            assertTrue(columns.contains("DECIMAL(15, 2)"), "Should handle DECIMAL");
            assertTrue(columns.contains("DATE"), "Should handle DATE");
            assertTrue(columns.contains("TIME"), "Should handle TIME");
        }

        @Test
        @DisplayName("Should handle empty schema")
        void testEmptySchema() {
            EventSchema schema = new EventSchema("TestEvent", List.of());
            String columns = schema.toFlinkColumns();
            assertNotNull(columns, "Should return non-null for empty schema");
            assertTrue(columns.isEmpty() || columns.trim().isEmpty(), 
                    "Should return empty string for empty schema");
        }

        @Test
        @DisplayName("Should handle single field schema")
        void testSingleFieldSchema() {
            EventSchema schema = new EventSchema("TestEvent", List.of(
                    new EventSchema.Field("event_id", "STRING")
            ));

            String columns = schema.toFlinkColumns();
            assertTrue(columns.contains("`event_id` STRING"), "Should have single field");
            assertFalse(columns.contains(","), "Should not have comma for single field");
        }

        @Test
        @DisplayName("Should format multiple fields with commas")
        void testMultipleFieldsFormatting() {
            EventSchema schema = new EventSchema("TestEvent", List.of(
                    new EventSchema.Field("field1", "STRING"),
                    new EventSchema.Field("field2", "INT"),
                    new EventSchema.Field("field3", "BIGINT")
            ));

            String columns = schema.toFlinkColumns();
            // Count commas - should have 2 for 3 fields
            long commaCount = columns.chars().filter(ch -> ch == ',').count();
            assertEquals(2, commaCount, "Should have 2 commas for 3 fields");
        }
    }

    @Nested
    @DisplayName("Edge Cases Tests")
    class EdgeCaseTests {

        @Test
        @DisplayName("Should handle fields with special characters in names")
        void testSpecialCharacterFieldNames() {
            EventSchema schema = new EventSchema("TestEvent", List.of(
                    new EventSchema.Field("field_name", "STRING"),
                    new EventSchema.Field("field-name", "STRING"),
                    new EventSchema.Field("field.name", "STRING")
            ));

            String columns = schema.toFlinkColumns();
            assertTrue(columns.contains("`field_name`"), "Should handle underscore");
            assertTrue(columns.contains("`field-name`"), "Should handle hyphen");
            assertTrue(columns.contains("`field.name`"), "Should handle dot");
        }

        @Test
        @DisplayName("Should handle reserved keyword field names")
        void testReservedKeywordFieldNames() {
            EventSchema schema = new EventSchema("TestEvent", List.of(
                    new EventSchema.Field("select", "STRING"),
                    new EventSchema.Field("from", "STRING"),
                    new EventSchema.Field("where", "STRING"),
                    new EventSchema.Field("group", "STRING"),
                    new EventSchema.Field("order", "STRING")
            ));

            String columns = schema.toFlinkColumns();
            assertTrue(columns.contains("`select`"), "Should escape reserved keyword");
            assertTrue(columns.contains("`from`"), "Should escape reserved keyword");
            assertTrue(columns.contains("`where`"), "Should escape reserved keyword");
            assertTrue(columns.contains("`group`"), "Should escape reserved keyword");
            assertTrue(columns.contains("`order`"), "Should escape reserved keyword");
        }

        @Test
        @DisplayName("Should handle case-sensitive field names")
        void testCaseSensitiveFieldNames() {
            EventSchema schema = new EventSchema("TestEvent", List.of(
                    new EventSchema.Field("EventId", "STRING"),
                    new EventSchema.Field("userId", "STRING"),
                    new EventSchema.Field("AMOUNT", "STRING")
            ));

            assertTrue(schema.hasField("EventId"), "Should find EventId");
            assertTrue(schema.hasField("userId"), "Should find userId");
            assertTrue(schema.hasField("AMOUNT"), "Should find AMOUNT");
            assertFalse(schema.hasField("eventid"), "Should be case-sensitive");
        }
    }
}

