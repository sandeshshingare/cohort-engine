package com.cred.cohort.flink.schema;

import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Functional tests for SchemaRegistryService.
 * Tests schema fetching, parsing, and type conversion from Avro to Flink types.
 */
@DisplayName("SchemaRegistryService Functional Tests")
class SchemaRegistryServiceTest {

    private MockWebServer mockWebServer;
    private SchemaRegistryService schemaService;

    @BeforeEach
    void setUp() throws IOException {
        mockWebServer = new MockWebServer();
        mockWebServer.start();
        String baseUrl = mockWebServer.url("/").toString().replaceAll("/$", "");
        schemaService = new SchemaRegistryService(baseUrl);
    }

    @AfterEach
    void tearDown() throws IOException {
        mockWebServer.shutdown();
    }

    @Nested
    @DisplayName("Schema Fetching Tests")
    class SchemaFetchingTests {

        @Test
        @DisplayName("Should fetch schema from registry")
        void testFetchSchema() throws IOException {
            String avroSchema = """
                    {
                        "type": "record",
                        "name": "BillPaymentEvent",
                        "fields": [
                            {"name": "event_id", "type": "string"},
                            {"name": "user_id", "type": "string"},
                            {"name": "event_time", "type": {"type": "long", "logicalType": "timestamp-millis"}},
                            {"name": "amount", "type": {"type": "bytes", "logicalType": "decimal", "precision": 15, "scale": 2}}
                        ]
                    }
                    """;

            String responseBody = String.format("""
                    {
                        "schema": "%s"
                    }
                    """, avroSchema.replace("\"", "\\\"").replace("\n", "\\n"));

            mockWebServer.enqueue(new MockResponse()
                    .setResponseCode(200)
                    .setBody(responseBody)
                    .addHeader("Content-Type", "application/json"));

            EventSchema schema = schemaService.getSchema("bill_payment");
            assertNotNull(schema, "Should fetch schema");
            assertEquals("BillPaymentEvent", schema.getName(), "Should have correct name");
            assertTrue(schema.hasField("event_id"), "Should have event_id field");
            assertTrue(schema.hasField("user_id"), "Should have user_id field");
            assertTrue(schema.hasField("event_time"), "Should have event_time field");
            assertTrue(schema.hasField("amount"), "Should have amount field");
        }

        @Test
        @DisplayName("Should use fallback schema when registry unavailable")
        void testFallbackSchema() {
            mockWebServer.enqueue(new MockResponse()
                    .setResponseCode(404));

            EventSchema schema = schemaService.getSchema("bill_payment");
            assertNotNull(schema, "Should return fallback schema");
            assertTrue(schema.hasRequiredFields(), "Fallback should have required fields");
        }

        @Test
        @DisplayName("Should cache schemas")
        void testSchemaCaching() throws IOException {
            String avroSchema = """
                    {
                        "type": "record",
                        "name": "TestEvent",
                        "fields": [
                            {"name": "event_id", "type": "string"}
                        ]
                    }
                    """;

            String responseBody = String.format("""
                    {
                        "schema": "%s"
                    }
                    """, avroSchema.replace("\"", "\\\"").replace("\n", "\\n"));

            mockWebServer.enqueue(new MockResponse()
                    .setResponseCode(200)
                    .setBody(responseBody)
                    .addHeader("Content-Type", "application/json"));

            // First call
            EventSchema schema1 = schemaService.getSchema("test_event");
            
            // Second call should use cache
            EventSchema schema2 = schemaService.getSchema("test_event");
            
            assertEquals(schema1, schema2, "Should return cached schema");
            assertEquals(1, mockWebServer.getRequestCount(), "Should only make one request");
        }

        @Test
        @DisplayName("Should convert subject name correctly")
        void testSubjectNameConversion() throws IOException {
            String avroSchema = """
                    {
                        "type": "record",
                        "name": "TestEvent",
                        "fields": [
                            {"name": "event_id", "type": "string"}
                        ]
                    }
                    """;

            String responseBody = String.format("""
                    {
                        "schema": "%s"
                    }
                    """, avroSchema.replace("\"", "\\\"").replace("\n", "\\n"));

            mockWebServer.enqueue(new MockResponse()
                    .setResponseCode(200)
                    .setBody(responseBody)
                    .addHeader("Content-Type", "application/json"));

            schemaService.getSchema("bill_payment");
            
            try {
                String requestPath = mockWebServer.takeRequest().getPath();
                assertTrue(requestPath.contains("bill-payment-value"), 
                        "Should convert event type to subject name");
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                fail("Interrupted while waiting for request");
            }
        }
    }

    @Nested
    @DisplayName("Type Conversion Tests")
    class TypeConversionTests {

        @Test
        @DisplayName("Should convert Avro primitive types to Flink types")
        void testPrimitiveTypeConversion() throws IOException {
            String avroSchema = """
                    {
                        "type": "record",
                        "name": "TestEvent",
                        "fields": [
                            {"name": "string_field", "type": "string"},
                            {"name": "int_field", "type": "int"},
                            {"name": "long_field", "type": "long"},
                            {"name": "float_field", "type": "float"},
                            {"name": "double_field", "type": "double"},
                            {"name": "boolean_field", "type": "boolean"},
                            {"name": "bytes_field", "type": "bytes"}
                        ]
                    }
                    """;

            String responseBody = String.format("""
                    {
                        "schema": "%s"
                    }
                    """, avroSchema.replace("\"", "\\\"").replace("\n", "\\n"));

            mockWebServer.enqueue(new MockResponse()
                    .setResponseCode(200)
                    .setBody(responseBody)
                    .addHeader("Content-Type", "application/json"));

            EventSchema schema = schemaService.getSchema("test_event");
            String columns = schema.toFlinkColumns();
            
            assertTrue(columns.contains("STRING"), "Should convert string");
            assertTrue(columns.contains("INT"), "Should convert int");
            assertTrue(columns.contains("BIGINT"), "Should convert long");
            assertTrue(columns.contains("FLOAT"), "Should convert float");
            assertTrue(columns.contains("DOUBLE"), "Should convert double");
            assertTrue(columns.contains("BOOLEAN"), "Should convert boolean");
            assertTrue(columns.contains("BYTES"), "Should convert bytes");
        }

        @Test
        @DisplayName("Should convert timestamp-millis logical type")
        void testTimestampMillisConversion() throws IOException {
            String avroSchema = """
                    {
                        "type": "record",
                        "name": "TestEvent",
                        "fields": [
                            {"name": "event_time", "type": {"type": "long", "logicalType": "timestamp-millis"}}
                        ]
                    }
                    """;

            String responseBody = String.format("""
                    {
                        "schema": "%s"
                    }
                    """, avroSchema.replace("\"", "\\\"").replace("\n", "\\n"));

            mockWebServer.enqueue(new MockResponse()
                    .setResponseCode(200)
                    .setBody(responseBody)
                    .addHeader("Content-Type", "application/json"));

            EventSchema schema = schemaService.getSchema("test_event");
            // Check that the field type is TIMESTAMP(3) before toFlinkColumns() converts event_time to BIGINT
            assertTrue(schema.getField("event_time").isPresent(), "Should have event_time field");
            assertEquals("TIMESTAMP(3)", schema.getField("event_time").get().getFlinkType(),
                    "Should convert timestamp-millis to TIMESTAMP(3)");
            // Verify that toFlinkColumns() converts event_time to BIGINT
            String columns = schema.toFlinkColumns();
            assertTrue(columns.contains("`event_time` BIGINT"),
                    "Should convert event_time to BIGINT in column definition");
        }

        @Test
        @DisplayName("Should convert timestamp-micros logical type")
        void testTimestampMicrosConversion() throws IOException {
            String avroSchema = """
                    {
                        "type": "record",
                        "name": "TestEvent",
                        "fields": [
                            {"name": "event_time", "type": {"type": "long", "logicalType": "timestamp-micros"}}
                        ]
                    }
                    """;

            String responseBody = String.format("""
                    {
                        "schema": "%s"
                    }
                    """, avroSchema.replace("\"", "\\\"").replace("\n", "\\n"));

            mockWebServer.enqueue(new MockResponse()
                    .setResponseCode(200)
                    .setBody(responseBody)
                    .addHeader("Content-Type", "application/json"));

            EventSchema schema = schemaService.getSchema("test_event");
            // Check that the field type is TIMESTAMP(3) before toFlinkColumns() converts event_time to BIGINT
            assertTrue(schema.getField("event_time").isPresent(), "Should have event_time field");
            assertEquals("TIMESTAMP(3)", schema.getField("event_time").get().getFlinkType(),
                    "Should convert timestamp-micros to TIMESTAMP(3)");
            // Verify that toFlinkColumns() converts event_time to BIGINT
            String columns = schema.toFlinkColumns();
            assertTrue(columns.contains("`event_time` BIGINT"),
                    "Should convert event_time to BIGINT in column definition");
        }

        @Test
        @DisplayName("Should convert decimal logical type with precision and scale")
        void testDecimalConversion() throws IOException {
            String avroSchema = """
                    {
                        "type": "record",
                        "name": "TestEvent",
                        "fields": [
                            {"name": "amount", "type": {"type": "bytes", "logicalType": "decimal", "precision": 15, "scale": 2}}
                        ]
                    }
                    """;

            String responseBody = String.format("""
                    {
                        "schema": "%s"
                    }
                    """, avroSchema.replace("\"", "\\\"").replace("\n", "\\n"));

            mockWebServer.enqueue(new MockResponse()
                    .setResponseCode(200)
                    .setBody(responseBody)
                    .addHeader("Content-Type", "application/json"));

            EventSchema schema = schemaService.getSchema("test_event");
            String columns = schema.toFlinkColumns();
            
            assertTrue(columns.contains("DECIMAL(15, 2)"), 
                    "Should convert decimal with precision and scale");
        }

        @Test
        @DisplayName("Should convert date logical type")
        void testDateConversion() throws IOException {
            String avroSchema = """
                    {
                        "type": "record",
                        "name": "TestEvent",
                        "fields": [
                            {"name": "date_field", "type": {"type": "int", "logicalType": "date"}}
                        ]
                    }
                    """;

            String responseBody = String.format("""
                    {
                        "schema": "%s"
                    }
                    """, avroSchema.replace("\"", "\\\"").replace("\n", "\\n"));

            mockWebServer.enqueue(new MockResponse()
                    .setResponseCode(200)
                    .setBody(responseBody)
                    .addHeader("Content-Type", "application/json"));

            EventSchema schema = schemaService.getSchema("test_event");
            String columns = schema.toFlinkColumns();
            
            assertTrue(columns.contains("DATE"), "Should convert date to DATE");
        }

        @Test
        @DisplayName("Should convert time-millis logical type")
        void testTimeMillisConversion() throws IOException {
            String avroSchema = """
                    {
                        "type": "record",
                        "name": "TestEvent",
                        "fields": [
                            {"name": "time_field", "type": {"type": "int", "logicalType": "time-millis"}}
                        ]
                    }
                    """;

            String responseBody = String.format("""
                    {
                        "schema": "%s"
                    }
                    """, avroSchema.replace("\"", "\\\"").replace("\n", "\\n"));

            mockWebServer.enqueue(new MockResponse()
                    .setResponseCode(200)
                    .setBody(responseBody)
                    .addHeader("Content-Type", "application/json"));

            EventSchema schema = schemaService.getSchema("test_event");
            String columns = schema.toFlinkColumns();
            
            assertTrue(columns.contains("TIME"), "Should convert time-millis to TIME");
        }

        @Test
        @DisplayName("Should handle union types with null")
        void testUnionTypeWithNull() throws IOException {
            String avroSchema = """
                    {
                        "type": "record",
                        "name": "TestEvent",
                        "fields": [
                            {"name": "optional_field", "type": ["null", "string"]}
                        ]
                    }
                    """;

            String responseBody = String.format("""
                    {
                        "schema": "%s"
                    }
                    """, avroSchema.replace("\"", "\\\"").replace("\n", "\\n"));

            mockWebServer.enqueue(new MockResponse()
                    .setResponseCode(200)
                    .setBody(responseBody)
                    .addHeader("Content-Type", "application/json"));

            EventSchema schema = schemaService.getSchema("test_event");
            String columns = schema.toFlinkColumns();
            
            assertTrue(columns.contains("STRING"), 
                    "Should extract non-null type from union");
        }
    }

    @Nested
    @DisplayName("Fallback Schema Tests")
    class FallbackSchemaTests {

        @Test
        @DisplayName("Should create fallback schema for bill_payment event")
        void testBillPaymentFallback() {
            mockWebServer.enqueue(new MockResponse().setResponseCode(404));
            
            EventSchema schema = schemaService.getSchema("bill_payment");
            assertTrue(schema.hasField("amount"), "Should have amount field");
            assertTrue(schema.hasField("status"), "Should have status field");
            assertTrue(schema.hasField("biller_id"), "Should have biller_id field");
        }

        @Test
        @DisplayName("Should create fallback schema for reward_redemption event")
        void testRewardRedemptionFallback() {
            mockWebServer.enqueue(new MockResponse().setResponseCode(404));
            
            EventSchema schema = schemaService.getSchema("reward_redemption");
            assertTrue(schema.hasField("reward_type"), "Should have reward_type field");
            assertTrue(schema.hasField("coins_spent"), "Should have coins_spent field");
            assertTrue(schema.hasField("reward_value"), "Should have reward_value field");
        }

        @Test
        @DisplayName("Should create fallback schema for referral_completed event")
        void testReferralCompletedFallback() {
            mockWebServer.enqueue(new MockResponse().setResponseCode(404));
            
            EventSchema schema = schemaService.getSchema("referral_completed");
            assertTrue(schema.hasField("referred_user_id"), "Should have referred_user_id field");
            assertTrue(schema.hasField("status"), "Should have status field");
            assertTrue(schema.hasField("bonus_coins"), "Should have bonus_coins field");
        }

        @Test
        @DisplayName("Should create fallback schema for game_event")
        void testGameEventFallback() {
            mockWebServer.enqueue(new MockResponse().setResponseCode(404));
            
            EventSchema schema = schemaService.getSchema("game_event");
            assertTrue(schema.hasField("game_type"), "Should have game_type field");
            assertTrue(schema.hasField("game_id"), "Should have game_id field");
            assertTrue(schema.hasField("jackpot_id"), "Should have jackpot_id field");
        }

        @Test
        @DisplayName("Should create generic fallback for unknown event types")
        void testGenericFallback() {
            mockWebServer.enqueue(new MockResponse().setResponseCode(404));
            
            EventSchema schema = schemaService.getSchema("unknown_event");
            assertTrue(schema.hasRequiredFields(), 
                    "Should have required fields even for unknown event");
        }
    }

    @Nested
    @DisplayName("Cache Management Tests")
    class CacheManagementTests {

        @Test
        @DisplayName("Should clear cache")
        void testClearCache() throws IOException {
            String avroSchema = """
                    {
                        "type": "record",
                        "name": "TestEvent",
                        "fields": [
                            {"name": "event_id", "type": "string"}
                        ]
                    }
                    """;

            String responseBody = String.format("""
                    {
                        "schema": "%s"
                    }
                    """, avroSchema.replace("\"", "\\\"").replace("\n", "\\n"));

            mockWebServer.enqueue(new MockResponse()
                    .setResponseCode(200)
                    .setBody(responseBody)
                    .addHeader("Content-Type", "application/json"));

            schemaService.getSchema("test_event");
            assertEquals(1, mockWebServer.getRequestCount(), "Should make one request");

            schemaService.clearCache();
            
            mockWebServer.enqueue(new MockResponse()
                    .setResponseCode(200)
                    .setBody(responseBody)
                    .addHeader("Content-Type", "application/json"));

            schemaService.getSchema("test_event");
            assertEquals(2, mockWebServer.getRequestCount(), 
                    "Should make new request after cache clear");
        }
    }
}

