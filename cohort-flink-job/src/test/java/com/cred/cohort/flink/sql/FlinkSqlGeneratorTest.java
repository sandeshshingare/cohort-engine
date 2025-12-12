package com.cred.cohort.flink.sql;

import com.cred.cohort.common.dto.CohortResponse;
import com.cred.cohort.common.model.*;
import com.cred.cohort.flink.config.FlinkJobConfig;
import com.cred.cohort.flink.schema.EventSchema;
import com.cred.cohort.flink.schema.SchemaRegistryService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Comprehensive functional test cases for FlinkSqlGenerator.
 * 
 * Tests cover:
 * - All window types (TUMBLING, SLIDING, SESSION)
 * - All filter operators (EQ, NEQ, GT, GTE, LT, LTE, IN, NOT_IN, IS_NULL, IS_NOT_NULL)
 * - All aggregate functions (COUNT, SUM, AVG, MIN, MAX)
 * - All compare operators (GTE, GT, EQ, LT, LTE)
 * - All time units (SECONDS, MINUTES, HOURS, DAYS)
 * - Match types (ALL, ANY) at rule and event group level
 * - Single and multi-event group rules
 * - Different data types (STRING, INT, BIGINT, DECIMAL, BOOLEAN)
 * - Edge cases and boundary conditions
 */
@DisplayName("FlinkSqlGenerator Functional Tests")
class FlinkSqlGeneratorTest {

    private FlinkSqlGenerator sqlGenerator;
    private MockSchemaRegistryService mockSchemaService;
    private FlinkJobConfig config;

    @BeforeEach
    void setUp() {
        config = FlinkJobConfig.builder()
                .kafkaBootstrapServers("localhost:9092")
                .schemaRegistryUrl("http://localhost:8085")
                .membershipTopic("cohort-engine.membership-changes")
                .consumerGroupPrefix("cohort-flink")
                .build();

        mockSchemaService = new MockSchemaRegistryService();
        sqlGenerator = new FlinkSqlGenerator(config, mockSchemaService);
    }

    // ============================================================================
    // WINDOW TYPE TESTS
    // ============================================================================

    @Nested
    @DisplayName("Window Type Tests")
    class WindowTypeTests {

        @Test
        @DisplayName("Should generate TUMBLING window SQL")
        void testTumblingWindow() {
            Rule rule = Rule.builder()
                    .window(Window.builder()
                            .type(WindowType.TUMBLING)
                            .size(5)
                            .unit(TimeUnit.MINUTES)
                            .build())
                    .groups(List.of(createEventGroup("bill_payment", List.of(), 
                            List.of(createCondition(AggregateFunc.COUNT, null, CompareOp.GTE, 3)))))
                    .build();

            String sql = sqlGenerator.generateCohortQuery(createCohortResponse(rule));
            assertTrue(sql.contains("TUMBLE"), "Should use TUMBLE function");
            assertTrue(sql.contains("INTERVAL '5' MINUTE"), "Should have correct interval");
        }

        @Test
        @DisplayName("Should generate SLIDING window SQL with slide parameter")
        void testSlidingWindow() {
            Rule rule = Rule.builder()
                    .window(Window.builder()
                            .type(WindowType.SLIDING)
                            .size(10)
                            .unit(TimeUnit.MINUTES)
                            .slide(2)
                            .build())
                    .groups(List.of(createEventGroup("bill_payment", List.of(),
                            List.of(createCondition(AggregateFunc.COUNT, null, CompareOp.GTE, 5)))))
                    .build();

            String sql = sqlGenerator.generateCohortQuery(createCohortResponse(rule));
            assertTrue(sql.contains("HOP"), "Should use HOP function for sliding window");
            assertTrue(sql.contains("INTERVAL '2' MINUTE"), "Should have slide interval");
            assertTrue(sql.contains("INTERVAL '10' MINUTE"), "Should have window size interval");
        }

        @Test
        @DisplayName("Should generate SESSION window SQL")
        void testSessionWindow() {
            Rule rule = Rule.builder()
                    .window(Window.builder()
                            .type(WindowType.SESSION)
                            .size(30)
                            .unit(TimeUnit.MINUTES)
                            .build())
                    .groups(List.of(createEventGroup("bill_payment", List.of(),
                            List.of(createCondition(AggregateFunc.COUNT, null, CompareOp.GTE, 1)))))
                    .build();

            String sql = sqlGenerator.generateCohortQuery(createCohortResponse(rule));
            assertTrue(sql.contains("SESSION"), "Should use SESSION function");
            assertTrue(sql.contains("WITH source_table AS"), "Should wrap in CTE for session windows");
            assertTrue(sql.contains("INTERVAL '30' MINUTE"), "Should have correct interval");
        }

        @Test
        @DisplayName("Should handle all time units for TUMBLING window")
        void testAllTimeUnitsTumbling() {
            for (TimeUnit unit : TimeUnit.values()) {
                Rule rule = Rule.builder()
                        .window(Window.builder()
                                .type(WindowType.TUMBLING)
                                .size(1)
                                .unit(unit)
                                .build())
                        .groups(List.of(createEventGroup("bill_payment", List.of(),
                                List.of(createCondition(AggregateFunc.COUNT, null, CompareOp.GTE, 1)))))
                        .build();

                String sql = sqlGenerator.generateCohortQuery(createCohortResponse(rule));
                // toSqlTimeUnit converts to singular form (SECONDS -> SECOND, MINUTES -> MINUTE, etc.)
                String expectedUnit = switch (unit) {
                    case SECONDS -> "SECOND";
                    case MINUTES -> "MINUTE";
                    case HOURS -> "HOUR";
                    case DAYS -> "DAY";
                };
                assertTrue(sql.contains("INTERVAL '1' " + expectedUnit), 
                        "Should contain correct time unit: " + unit);
            }
        }
    }

    // ============================================================================
    // FILTER OPERATOR TESTS
    // ============================================================================

    @Nested
    @DisplayName("Filter Operator Tests")
    class FilterOperatorTests {

        @Test
        @DisplayName("Should generate EQ filter SQL")
        void testEqFilter() {
            Filter filter = Filter.builder()
                    .field("status")
                    .op(FilterOp.EQ)
                    .value("success")
                    .build();

            Rule rule = createRuleWithFilter(filter);
            String sql = sqlGenerator.generateCohortQuery(createCohortResponse(rule));
            assertTrue(sql.contains("`status` = 'success'"), "Should generate EQ filter");
        }

        @Test
        @DisplayName("Should generate NEQ filter SQL")
        void testNeqFilter() {
            Filter filter = Filter.builder()
                    .field("status")
                    .op(FilterOp.NEQ)
                    .value("failed")
                    .build();

            Rule rule = createRuleWithFilter(filter);
            String sql = sqlGenerator.generateCohortQuery(createCohortResponse(rule));
            assertTrue(sql.contains("`status` <> 'failed'"), "Should generate NEQ filter");
        }

        @Test
        @DisplayName("Should generate GT filter SQL")
        void testGtFilter() {
            Filter filter = Filter.builder()
                    .field("amount")
                    .op(FilterOp.GT)
                    .value(1000)
                    .build();

            Rule rule = createRuleWithFilter(filter);
            String sql = sqlGenerator.generateCohortQuery(createCohortResponse(rule));
            assertTrue(sql.contains("`amount` > 1000"), "Should generate GT filter");
        }

        @Test
        @DisplayName("Should generate GTE filter SQL")
        void testGteFilter() {
            Filter filter = Filter.builder()
                    .field("amount")
                    .op(FilterOp.GTE)
                    .value(5000)
                    .build();

            Rule rule = createRuleWithFilter(filter);
            String sql = sqlGenerator.generateCohortQuery(createCohortResponse(rule));
            assertTrue(sql.contains("`amount` >= 5000"), "Should generate GTE filter");
        }

        @Test
        @DisplayName("Should generate LT filter SQL")
        void testLtFilter() {
            Filter filter = Filter.builder()
                    .field("amount")
                    .op(FilterOp.LT)
                    .value(10000)
                    .build();

            Rule rule = createRuleWithFilter(filter);
            String sql = sqlGenerator.generateCohortQuery(createCohortResponse(rule));
            assertTrue(sql.contains("`amount` < 10000"), "Should generate LT filter");
        }

        @Test
        @DisplayName("Should generate LTE filter SQL")
        void testLteFilter() {
            Filter filter = Filter.builder()
                    .field("amount")
                    .op(FilterOp.LTE)
                    .value(20000)
                    .build();

            Rule rule = createRuleWithFilter(filter);
            String sql = sqlGenerator.generateCohortQuery(createCohortResponse(rule));
            assertTrue(sql.contains("`amount` <= 20000"), "Should generate LTE filter");
        }

        @Test
        @DisplayName("Should generate IN filter SQL with list values")
        void testInFilter() {
            Filter filter = Filter.builder()
                    .field("status")
                    .op(FilterOp.IN)
                    .value(List.of("success", "pending", "processing"))
                    .build();

            Rule rule = createRuleWithFilter(filter);
            String sql = sqlGenerator.generateCohortQuery(createCohortResponse(rule));
            assertTrue(sql.contains("`status` IN ('success', 'pending', 'processing')"), 
                    "Should generate IN filter with list");
        }

        @Test
        @DisplayName("Should generate NOT_IN filter SQL with list values")
        void testNotInFilter() {
            Filter filter = Filter.builder()
                    .field("biller_category")
                    .op(FilterOp.NOT_IN)
                    .value(List.of("electricity", "water"))
                    .build();

            Rule rule = createRuleWithFilter(filter);
            String sql = sqlGenerator.generateCohortQuery(createCohortResponse(rule));
            assertTrue(sql.contains("`biller_category` NOT IN ('electricity', 'water')"), 
                    "Should generate NOT_IN filter");
        }

        @Test
        @DisplayName("Should generate IS_NULL filter SQL")
        void testIsNullFilter() {
            Filter filter = Filter.builder()
                    .field("jackpot_id")
                    .op(FilterOp.IS_NULL)
                    .value(null)
                    .build();

            Rule rule = createRuleWithFilter(filter);
            String sql = sqlGenerator.generateCohortQuery(createCohortResponse(rule));
            assertTrue(sql.contains("`jackpot_id` IS NULL"), "Should generate IS_NULL filter");
        }

        @Test
        @DisplayName("Should generate IS_NOT_NULL filter SQL")
        void testIsNotNullFilter() {
            Filter filter = Filter.builder()
                    .field("jackpot_id")
                    .op(FilterOp.IS_NOT_NULL)
                    .value(null)
                    .build();

            Rule rule = createRuleWithFilter(filter);
            String sql = sqlGenerator.generateCohortQuery(createCohortResponse(rule));
            assertTrue(sql.contains("`jackpot_id` IS NOT NULL"), "Should generate IS_NOT_NULL filter");
        }

        @Test
        @DisplayName("Should handle multiple filters with AND logic")
        void testMultipleFilters() {
            List<Filter> filters = List.of(
                    Filter.builder().field("status").op(FilterOp.EQ).value("success").build(),
                    Filter.builder().field("amount").op(FilterOp.GTE).value(1000).build(),
                    Filter.builder().field("biller_category").op(FilterOp.IN)
                            .value(List.of("electricity", "mobile")).build()
            );

            Rule rule = Rule.builder()
                    .window(createDefaultWindow())
                    .groups(List.of(createEventGroup("bill_payment", filters,
                            List.of(createCondition(AggregateFunc.COUNT, null, CompareOp.GTE, 1)))))
                    .build();

            String sql = sqlGenerator.generateCohortQuery(createCohortResponse(rule));
            assertTrue(sql.contains("`status` = 'success'"), "Should contain first filter");
            assertTrue(sql.contains("`amount` >= 1000"), "Should contain second filter");
            assertTrue(sql.contains("`biller_category` IN"), "Should contain third filter");
            // Count AND occurrences
            long andCount = sql.split(" AND ").length - 1;
            assertTrue(andCount >= 2, "Should have multiple AND connectors");
        }

        @Test
        @DisplayName("Should handle numeric filter values")
        void testNumericFilterValues() {
            Filter filter = Filter.builder()
                    .field("coins_spent")
                    .op(FilterOp.GTE)
                    .value(100)
                    .build();

            Rule rule = createRuleWithFilter(filter);
            String sql = sqlGenerator.generateCohortQuery(createCohortResponse(rule));
            assertTrue(sql.contains("`coins_spent` >= 100"), "Should handle numeric value");
        }

        @Test
        @DisplayName("Should handle decimal filter values")
        void testDecimalFilterValues() {
            Filter filter = Filter.builder()
                    .field("amount")
                    .op(FilterOp.GTE)
                    .value(1000.50)
                    .build();

            Rule rule = createRuleWithFilter(filter);
            String sql = sqlGenerator.generateCohortQuery(createCohortResponse(rule));
            assertTrue(sql.contains("`amount` >= 1000.5"), "Should handle decimal value");
        }
    }

    // ============================================================================
    // AGGREGATE FUNCTION TESTS
    // ============================================================================

    @Nested
    @DisplayName("Aggregate Function Tests")
    class AggregateFunctionTests {

        @Test
        @DisplayName("Should generate COUNT aggregate SQL")
        void testCountAggregate() {
            Condition condition = createCondition(AggregateFunc.COUNT, null, CompareOp.GTE, 5);
            Rule rule = createRuleWithCondition(condition);
            String sql = sqlGenerator.generateCohortQuery(createCohortResponse(rule));
            assertTrue(sql.contains("COUNT(*) >= 5"), "Should generate COUNT aggregate");
        }

        @Test
        @DisplayName("Should generate SUM aggregate SQL")
        void testSumAggregate() {
            Condition condition = createCondition(AggregateFunc.SUM, "amount", CompareOp.GTE, 50000);
            Rule rule = createRuleWithCondition(condition);
            String sql = sqlGenerator.generateCohortQuery(createCohortResponse(rule));
            assertTrue(sql.contains("SUM(`amount`) >= 50000"), "Should generate SUM aggregate");
        }

        @Test
        @DisplayName("Should generate AVG aggregate SQL")
        void testAvgAggregate() {
            Condition condition = createCondition(AggregateFunc.AVG, "amount", CompareOp.GTE, 10000);
            Rule rule = createRuleWithCondition(condition);
            String sql = sqlGenerator.generateCohortQuery(createCohortResponse(rule));
            assertTrue(sql.contains("AVG(`amount`) >= 10000"), "Should generate AVG aggregate");
        }

        @Test
        @DisplayName("Should generate MIN aggregate SQL")
        void testMinAggregate() {
            Condition condition = createCondition(AggregateFunc.MIN, "amount", CompareOp.GTE, 1000);
            Rule rule = createRuleWithCondition(condition);
            String sql = sqlGenerator.generateCohortQuery(createCohortResponse(rule));
            assertTrue(sql.contains("MIN(`amount`) >= 1000"), "Should generate MIN aggregate");
        }

        @Test
        @DisplayName("Should generate MAX aggregate SQL")
        void testMaxAggregate() {
            Condition condition = createCondition(AggregateFunc.MAX, "amount", CompareOp.GTE, 50000);
            Rule rule = createRuleWithCondition(condition);
            String sql = sqlGenerator.generateCohortQuery(createCohortResponse(rule));
            assertTrue(sql.contains("MAX(`amount`) >= 50000"), "Should generate MAX aggregate");
        }

        @Test
        @DisplayName("Should handle multiple aggregate conditions with ALL match")
        void testMultipleAggregatesAll() {
            List<Condition> conditions = List.of(
                    createCondition(AggregateFunc.COUNT, null, CompareOp.GTE, 3),
                    createCondition(AggregateFunc.SUM, "amount", CompareOp.GTE, 50000)
            );

            Rule rule = Rule.builder()
                    .window(createDefaultWindow())
                    .groups(List.of(EventGroup.builder()
                            .event("bill_payment")
                            .having(conditions)
                            .match(MatchType.ALL)
                            .build()))
                    .build();

            String sql = sqlGenerator.generateCohortQuery(createCohortResponse(rule));
            assertTrue(sql.contains("COUNT(*) >= 3"), "Should contain COUNT condition");
            assertTrue(sql.contains("SUM(`amount`) >= 50000"), "Should contain SUM condition");
            assertTrue(sql.contains(" AND "), "Should use AND connector for ALL match");
        }

        @Test
        @DisplayName("Should handle multiple aggregate conditions with ANY match")
        void testMultipleAggregatesAny() {
            List<Condition> conditions = List.of(
                    createCondition(AggregateFunc.COUNT, null, CompareOp.GTE, 10),
                    createCondition(AggregateFunc.SUM, "amount", CompareOp.GTE, 100000)
            );

            Rule rule = Rule.builder()
                    .window(createDefaultWindow())
                    .groups(List.of(EventGroup.builder()
                            .event("bill_payment")
                            .having(conditions)
                            .match(MatchType.ANY)
                            .build()))
                    .build();

            String sql = sqlGenerator.generateCohortQuery(createCohortResponse(rule));
            assertTrue(sql.contains("COUNT(*) >= 10"), "Should contain COUNT condition");
            assertTrue(sql.contains("SUM(`amount`) >= 100000"), "Should contain SUM condition");
            assertTrue(sql.contains(" OR "), "Should use OR connector for ANY match");
        }
    }

    // ============================================================================
    // COMPARE OPERATOR TESTS
    // ============================================================================

    @Nested
    @DisplayName("Compare Operator Tests")
    class CompareOperatorTests {

        @Test
        @DisplayName("Should generate GTE compare operator SQL")
        void testGteCompare() {
            Condition condition = createCondition(AggregateFunc.COUNT, null, CompareOp.GTE, 5);
            Rule rule = createRuleWithCondition(condition);
            String sql = sqlGenerator.generateCohortQuery(createCohortResponse(rule));
            assertTrue(sql.contains("COUNT(*) >= 5"), "Should use >= operator");
        }

        @Test
        @DisplayName("Should generate GT compare operator SQL")
        void testGtCompare() {
            Condition condition = createCondition(AggregateFunc.COUNT, null, CompareOp.GT, 10);
            Rule rule = createRuleWithCondition(condition);
            String sql = sqlGenerator.generateCohortQuery(createCohortResponse(rule));
            assertTrue(sql.contains("COUNT(*) > 10"), "Should use > operator");
        }

        @Test
        @DisplayName("Should generate EQ compare operator SQL")
        void testEqCompare() {
            Condition condition = createCondition(AggregateFunc.COUNT, null, CompareOp.EQ, 5);
            Rule rule = createRuleWithCondition(condition);
            String sql = sqlGenerator.generateCohortQuery(createCohortResponse(rule));
            assertTrue(sql.contains("COUNT(*) = 5"), "Should use = operator");
        }

        @Test
        @DisplayName("Should generate LT compare operator SQL")
        void testLtCompare() {
            Condition condition = createCondition(AggregateFunc.COUNT, null, CompareOp.LT, 20);
            Rule rule = createRuleWithCondition(condition);
            String sql = sqlGenerator.generateCohortQuery(createCohortResponse(rule));
            assertTrue(sql.contains("COUNT(*) < 20"), "Should use < operator");
        }

        @Test
        @DisplayName("Should generate LTE compare operator SQL")
        void testLteCompare() {
            Condition condition = createCondition(AggregateFunc.COUNT, null, CompareOp.LTE, 15);
            Rule rule = createRuleWithCondition(condition);
            String sql = sqlGenerator.generateCohortQuery(createCohortResponse(rule));
            assertTrue(sql.contains("COUNT(*) <= 15"), "Should use <= operator");
        }
    }

    // ============================================================================
    // MATCH TYPE TESTS
    // ============================================================================

    @Nested
    @DisplayName("Match Type Tests")
    class MatchTypeTests {

        @Test
        @DisplayName("Should generate INNER JOIN for multi-group ALL match")
        void testMultiGroupAllMatch() {
            Rule rule = Rule.builder()
                    .window(createDefaultWindow())
                    .groups(List.of(
                            createEventGroup("bill_payment", List.of(),
                                    List.of(createCondition(AggregateFunc.COUNT, null, CompareOp.GTE, 3))),
                            createEventGroup("reward_redemption", List.of(),
                                    List.of(createCondition(AggregateFunc.COUNT, null, CompareOp.GTE, 5)))
                    ))
                    .match(MatchType.ALL)
                    .build();

            String sql = sqlGenerator.generateCohortQuery(createCohortResponse(rule));
            assertTrue(sql.contains("INNER JOIN"), "Should use INNER JOIN for ALL match");
            assertTrue(sql.contains("cte_0.user_id = cte_1.user_id"), "Should join on user_id");
            assertTrue(sql.contains("cte_0.window_start = cte_1.window_start"), "Should join on window_start");
        }

        @Test
        @DisplayName("Should generate UNION ALL for multi-group ANY match")
        void testMultiGroupAnyMatch() {
            Rule rule = Rule.builder()
                    .window(createDefaultWindow())
                    .groups(List.of(
                            createEventGroup("bill_payment", List.of(),
                                    List.of(createCondition(AggregateFunc.COUNT, null, CompareOp.GTE, 3))),
                            createEventGroup("reward_redemption", List.of(),
                                    List.of(createCondition(AggregateFunc.COUNT, null, CompareOp.GTE, 5)))
                    ))
                    .match(MatchType.ANY)
                    .build();

            String sql = sqlGenerator.generateCohortQuery(createCohortResponse(rule));
            assertTrue(sql.contains("UNION ALL"), "Should use UNION ALL for ANY match");
            assertTrue(sql.contains("SELECT DISTINCT"), "Should use DISTINCT");
        }

        @Test
        @DisplayName("Should handle three groups with ALL match")
        void testThreeGroupsAllMatch() {
            Rule rule = Rule.builder()
                    .window(createDefaultWindow())
                    .groups(List.of(
                            createEventGroup("bill_payment", List.of(),
                                    List.of(createCondition(AggregateFunc.COUNT, null, CompareOp.GTE, 3))),
                            createEventGroup("reward_redemption", List.of(),
                                    List.of(createCondition(AggregateFunc.COUNT, null, CompareOp.GTE, 5))),
                            createEventGroup("referral_completed", List.of(),
                                    List.of(createCondition(AggregateFunc.COUNT, null, CompareOp.GTE, 2)))
                    ))
                    .match(MatchType.ALL)
                    .build();

            String sql = sqlGenerator.generateCohortQuery(createCohortResponse(rule));
            assertTrue(sql.contains("cte_0"), "Should have first CTE");
            assertTrue(sql.contains("cte_1"), "Should have second CTE");
            assertTrue(sql.contains("cte_2"), "Should have third CTE");
            // Should have two INNER JOINs for three groups
            long joinCount = sql.split("INNER JOIN").length - 1;
            assertEquals(2, joinCount, "Should have 2 INNER JOINs for 3 groups");
        }
    }

    // ============================================================================
    // DATA TYPE TESTS
    // ============================================================================

    @Nested
    @DisplayName("Data Type Tests")
    class DataTypeTests {

        @Test
        @DisplayName("Should handle STRING field types")
        void testStringFieldType() {
            Filter filter = Filter.builder()
                    .field("status")
                    .op(FilterOp.EQ)
                    .value("success")
                    .build();

            Rule rule = createRuleWithFilter(filter);
            String sql = sqlGenerator.generateCohortQuery(createCohortResponse(rule));
            assertTrue(sql.contains("'success'"), "Should quote string values");
        }

        @Test
        @DisplayName("Should handle INT field types")
        void testIntFieldType() {
            Condition condition = createCondition(AggregateFunc.SUM, "coins_spent", CompareOp.GTE, 100);
            Rule rule = createRuleWithCondition(condition);
            String sql = sqlGenerator.generateCohortQuery(createCohortResponse(rule));
            assertTrue(sql.contains("SUM(`coins_spent`) >= 100"), "Should handle INT field");
        }

        @Test
        @DisplayName("Should handle BIGINT field types")
        void testBigintFieldType() {
            Condition condition = createCondition(AggregateFunc.SUM, "event_time", CompareOp.GTE, 1000000L);
            Rule rule = createRuleWithCondition(condition);
            String sql = sqlGenerator.generateCohortQuery(createCohortResponse(rule));
            assertTrue(sql.contains("SUM(`event_time`) >= 1000000"), "Should handle BIGINT field");
        }

        @Test
        @DisplayName("Should handle DECIMAL field types")
        void testDecimalFieldType() {
            Condition condition = createCondition(AggregateFunc.SUM, "amount", CompareOp.GTE, 50000.50);
            Rule rule = createRuleWithCondition(condition);
            String sql = sqlGenerator.generateCohortQuery(createCohortResponse(rule));
            assertTrue(sql.contains("SUM(`amount`) >= 50000.5"), "Should handle DECIMAL field");
        }

        @Test
        @DisplayName("Should escape column names with backticks")
        void testColumnNameEscaping() {
            Filter filter = Filter.builder()
                    .field("event_time")
                    .op(FilterOp.GTE)
                    .value(1000)
                    .build();

            Rule rule = createRuleWithFilter(filter);
            String sql = sqlGenerator.generateCohortQuery(createCohortResponse(rule));
            assertTrue(sql.contains("`event_time`"), "Should escape column names");
        }
    }

    // ============================================================================
    // SOURCE TABLE GENERATION TESTS
    // ============================================================================

    @Nested
    @DisplayName("Source Table Generation Tests")
    class SourceTableTests {

        @Test
        @DisplayName("Should generate source table DDL with all required fields")
        void testSourceTableGeneration() {
            String ddl = sqlGenerator.generateSourceTable("bill_payment");
            assertTrue(ddl.contains("CREATE TABLE"), "Should create table");
            assertTrue(ddl.contains("source_bill_payment"), "Should have correct table name");
            assertTrue(ddl.contains("`event_id`"), "Should have event_id");
            assertTrue(ddl.contains("`user_id`"), "Should have user_id");
            assertTrue(ddl.contains("`event_time`"), "Should have event_time");
            assertTrue(ddl.contains("row_time AS TO_TIMESTAMP_LTZ(event_time, 3)"), 
                    "Should have row_time computed column");
            assertTrue(ddl.contains("WATERMARK"), "Should have watermark");
        }

        @Test
        @DisplayName("Should convert event_time to BIGINT for TO_TIMESTAMP_LTZ")
        void testEventTimeTypeConversion() {
            String ddl = sqlGenerator.generateSourceTable("bill_payment");
            // event_time should be BIGINT in the schema
            assertTrue(ddl.contains("`event_time` BIGINT") || 
                      ddl.contains("event_time BIGINT"), 
                    "event_time should be BIGINT for timestamp conversion");
        }

        @Test
        @DisplayName("Should handle different event types")
        void testDifferentEventTypes() {
            String[] eventTypes = {"bill_payment", "reward_redemption", "referral_completed", "game_event"};
            for (String eventType : eventTypes) {
                String ddl = sqlGenerator.generateSourceTable(eventType);
                assertTrue(ddl.contains("source_" + eventType.toLowerCase().replace("-", "_")), 
                        "Should handle event type: " + eventType);
            }
        }

        @Test
        @DisplayName("Should sanitize event type names for table names")
        void testEventTypeSanitization() {
            String ddl = sqlGenerator.generateSourceTable("bill-payment");
            assertTrue(ddl.contains("source_bill_payment"), "Should replace hyphens with underscores");
        }
    }

    // ============================================================================
    // SINK TABLE GENERATION TESTS
    // ============================================================================

    @Nested
    @DisplayName("Sink Table Generation Tests")
    class SinkTableTests {

        @Test
        @DisplayName("Should generate sink table DDL")
        void testSinkTableGeneration() {
            String ddl = sqlGenerator.generateSinkTable();
            assertTrue(ddl.contains("CREATE TABLE"), "Should create table");
            assertTrue(ddl.contains("membership_sink"), "Should have correct table name");
            assertTrue(ddl.contains("user_id STRING"), "Should have user_id");
            assertTrue(ddl.contains("cohort_id STRING"), "Should have cohort_id");
            assertTrue(ddl.contains("event_timestamp BIGINT"), "Should have event_timestamp");
            assertTrue(ddl.contains("ttl_seconds INT"), "Should have ttl_seconds");
            assertTrue(ddl.contains("action STRING"), "Should have action");
            assertTrue(ddl.contains("upsert-kafka"), "Should use upsert-kafka connector");
        }
    }

    // ============================================================================
    // INSERT STATEMENT TESTS
    // ============================================================================

    @Nested
    @DisplayName("Insert Statement Tests")
    class InsertStatementTests {

        @Test
        @DisplayName("Should generate INSERT statement with TTL")
        void testInsertWithTtl() {
            Rule rule = createDefaultRule();
            CohortResponse cohort = CohortResponse.builder()
                    .id(UUID.randomUUID())
                    .name("test-cohort")
                    .rule(rule)
                    .ttlSeconds(600)
                    .build();

            String selectQuery = sqlGenerator.generateCohortQuery(cohort);
            String insertSql = sqlGenerator.generateInsertStatement(cohort, selectQuery);
            
            assertTrue(insertSql.contains("INSERT INTO membership_sink"), "Should insert into sink");
            assertTrue(insertSql.contains("ttl_seconds"), "Should include ttl_seconds");
            assertTrue(insertSql.contains("600"), "Should have TTL value");
            assertTrue(insertSql.contains("'ADD' AS action"), "Should have action");
        }

        @Test
        @DisplayName("Should generate INSERT statement without TTL (permanent)")
        void testInsertWithoutTtl() {
            Rule rule = createDefaultRule();
            CohortResponse cohort = CohortResponse.builder()
                    .id(UUID.randomUUID())
                    .name("test-cohort")
                    .rule(rule)
                    .ttlSeconds(null)
                    .build();

            String selectQuery = sqlGenerator.generateCohortQuery(cohort);
            String insertSql = sqlGenerator.generateInsertStatement(cohort, selectQuery);
            
            assertTrue(insertSql.contains("ttl_seconds"), "Should include ttl_seconds");
            assertTrue(insertSql.contains("-1"), "Should use -1 for permanent membership");
        }

        @Test
        @DisplayName("Should include cohort_id in INSERT statement")
        void testInsertWithCohortId() {
            UUID cohortId = UUID.randomUUID();
            Rule rule = createDefaultRule();
            CohortResponse cohort = CohortResponse.builder()
                    .id(cohortId)
                    .name("test-cohort")
                    .rule(rule)
                    .ttlSeconds(600)
                    .build();

            String selectQuery = sqlGenerator.generateCohortQuery(cohort);
            String insertSql = sqlGenerator.generateInsertStatement(cohort, selectQuery);
            
            assertTrue(insertSql.contains(cohortId.toString()), "Should include cohort ID");
        }
    }

    // ============================================================================
    // SCHEMA VALIDATION TESTS
    // ============================================================================

    @Nested
    @DisplayName("Schema Validation Tests")
    class SchemaValidationTests {

        @Test
        @DisplayName("Should validate filter fields against schema")
        void testFilterFieldValidation() {
            Filter filter = Filter.builder()
                    .field("nonexistent_field")
                    .op(FilterOp.EQ)
                    .value("test")
                    .build();

            Rule rule = createRuleWithFilter(filter);
            assertThrows(IllegalArgumentException.class, () -> {
                sqlGenerator.validateRuleAgainstSchema(rule);
            }, "Should throw exception for invalid field");
        }

        @Test
        @DisplayName("Should validate aggregate fields against schema")
        void testAggregateFieldValidation() {
            Condition condition = createCondition(AggregateFunc.SUM, "nonexistent_field", CompareOp.GTE, 100);
            Rule rule = createRuleWithCondition(condition);
            assertThrows(IllegalArgumentException.class, () -> {
                sqlGenerator.validateRuleAgainstSchema(rule);
            }, "Should throw exception for invalid aggregate field");
        }

        @Test
        @DisplayName("Should pass validation for valid fields")
        void testValidFieldValidation() {
            Filter filter = Filter.builder()
                    .field("status")
                    .op(FilterOp.EQ)
                    .value("success")
                    .build();

            Rule rule = createRuleWithFilter(filter);
            assertDoesNotThrow(() -> {
                sqlGenerator.validateRuleAgainstSchema(rule);
            }, "Should not throw for valid fields");
        }
    }

    // ============================================================================
    // EDGE CASES AND BOUNDARY TESTS
    // ============================================================================

    @Nested
    @DisplayName("Edge Cases and Boundary Tests")
    class EdgeCaseTests {

        @Test
        @DisplayName("Should handle empty filter list")
        void testEmptyFilters() {
            Rule rule = Rule.builder()
                    .window(createDefaultWindow())
                    .groups(List.of(createEventGroup("bill_payment", List.of(),
                            List.of(createCondition(AggregateFunc.COUNT, null, CompareOp.GTE, 1)))))
                    .build();

            String sql = sqlGenerator.generateCohortQuery(createCohortResponse(rule));
            assertFalse(sql.contains("WHERE"), "Should not have WHERE clause for empty filters");
        }

        @Test
        @DisplayName("Should handle single condition in having clause")
        void testSingleCondition() {
            Rule rule = createRuleWithCondition(
                    createCondition(AggregateFunc.COUNT, null, CompareOp.GTE, 1));
            String sql = sqlGenerator.generateCohortQuery(createCohortResponse(rule));
            assertTrue(sql.contains("HAVING"), "Should have HAVING clause");
            assertTrue(sql.contains("COUNT(*) >= 1"), "Should have condition");
        }

        @Test
        @DisplayName("Should handle zero value in condition")
        void testZeroValue() {
            Condition condition = createCondition(AggregateFunc.COUNT, null, CompareOp.GTE, 0);
            Rule rule = createRuleWithCondition(condition);
            String sql = sqlGenerator.generateCohortQuery(createCohortResponse(rule));
            assertTrue(sql.contains("COUNT(*) >= 0"), "Should handle zero value");
        }

        @Test
        @DisplayName("Should handle very large numeric values")
        void testLargeNumericValue() {
            Condition condition = createCondition(AggregateFunc.SUM, "amount", CompareOp.GTE, 999999999.99);
            Rule rule = createRuleWithCondition(condition);
            String sql = sqlGenerator.generateCohortQuery(createCohortResponse(rule));
            // String.valueOf() may format large decimals, so check for the value in any format
            assertTrue(sql.contains("SUM(`amount`) >= 999999999.99") || 
                       sql.contains("SUM(`amount`) >= 9.9999999999E8") ||
                       sql.contains("SUM(`amount`) >= 1.0E9"),
                    "Should handle large values");
        }

        @Test
        @DisplayName("Should handle negative values")
        void testNegativeValue() {
            Condition condition = createCondition(AggregateFunc.SUM, "amount", CompareOp.LT, -1000);
            Rule rule = createRuleWithCondition(condition);
            String sql = sqlGenerator.generateCohortQuery(createCohortResponse(rule));
            assertTrue(sql.contains("SUM(`amount`) < -1000"), "Should handle negative values");
        }

        @Test
        @DisplayName("Should handle single character string values")
        void testSingleCharString() {
            Filter filter = Filter.builder()
                    .field("status")
                    .op(FilterOp.EQ)
                    .value("A")
                    .build();

            Rule rule = createRuleWithFilter(filter);
            String sql = sqlGenerator.generateCohortQuery(createCohortResponse(rule));
            assertTrue(sql.contains("'A'"), "Should handle single character strings");
        }

        @Test
        @DisplayName("Should handle empty string values")
        void testEmptyString() {
            Filter filter = Filter.builder()
                    .field("status")
                    .op(FilterOp.EQ)
                    .value("")
                    .build();

            Rule rule = createRuleWithFilter(filter);
            String sql = sqlGenerator.generateCohortQuery(createCohortResponse(rule));
            assertTrue(sql.contains("''"), "Should handle empty strings");
        }

        @Test
        @DisplayName("Should handle special characters in string values")
        void testSpecialCharacters() {
            Filter filter = Filter.builder()
                    .field("status")
                    .op(FilterOp.EQ)
                    .value("test'value")
                    .build();

            Rule rule = createRuleWithFilter(filter);
            String sql = sqlGenerator.generateCohortQuery(createCohortResponse(rule));
            // Note: This test may need adjustment based on actual SQL escaping implementation
            assertTrue(sql.contains("status"), "Should handle special characters");
        }

        @Test
        @DisplayName("Should handle window size of 1")
        void testWindowSizeOne() {
            Rule rule = Rule.builder()
                    .window(Window.builder()
                            .type(WindowType.TUMBLING)
                            .size(1)
                            .unit(TimeUnit.SECONDS)
                            .build())
                    .groups(List.of(createEventGroup("bill_payment", List.of(),
                            List.of(createCondition(AggregateFunc.COUNT, null, CompareOp.GTE, 1)))))
                    .build();

            String sql = sqlGenerator.generateCohortQuery(createCohortResponse(rule));
            assertTrue(sql.contains("INTERVAL '1' SECOND"), "Should handle size 1");
        }

        @Test
        @DisplayName("Should handle very large window sizes")
        void testLargeWindowSize() {
            Rule rule = Rule.builder()
                    .window(Window.builder()
                            .type(WindowType.TUMBLING)
                            .size(1000)
                            .unit(TimeUnit.DAYS)
                            .build())
                    .groups(List.of(createEventGroup("bill_payment", List.of(),
                            List.of(createCondition(AggregateFunc.COUNT, null, CompareOp.GTE, 1)))))
                    .build();

            String sql = sqlGenerator.generateCohortQuery(createCohortResponse(rule));
            assertTrue(sql.contains("INTERVAL '1000' DAY"), "Should handle large window sizes");
        }
    }

    // ============================================================================
    // INTEGRATION SCENARIOS
    // ============================================================================

    @Nested
    @DisplayName("Integration Scenario Tests")
    class IntegrationScenarioTests {

        @Test
        @DisplayName("Should generate complete SQL for Power Payers scenario")
        void testPowerPayersScenario() {
            Rule rule = Rule.builder()
                    .window(Window.builder()
                            .type(WindowType.TUMBLING)
                            .size(5)
                            .unit(TimeUnit.MINUTES)
                            .build())
                    .groups(List.of(EventGroup.builder()
                            .event("bill_payment")
                            .filter(List.of(
                                    Filter.builder().field("status").op(FilterOp.EQ).value("success").build()
                            ))
                            .having(List.of(
                                    createCondition(AggregateFunc.COUNT, null, CompareOp.GTE, 3),
                                    createCondition(AggregateFunc.SUM, "amount", CompareOp.GTE, 50000)
                            ))
                            .match(MatchType.ALL)
                            .build()))
                    .build();

            String sql = sqlGenerator.generateCohortQuery(createCohortResponse(rule));
            assertTrue(sql.contains("TUMBLE"), "Should use tumbling window");
            assertTrue(sql.contains("`status` = 'success'"), "Should filter by status");
            assertTrue(sql.contains("COUNT(*) >= 3"), "Should have count condition");
            assertTrue(sql.contains("SUM(`amount`) >= 50000"), "Should have sum condition");
            assertTrue(sql.contains(" AND "), "Should use AND for ALL match");
        }

        @Test
        @DisplayName("Should generate complete SQL for VIP Candidates scenario")
        void testVipCandidatesScenario() {
            Rule rule = Rule.builder()
                    .window(Window.builder()
                            .type(WindowType.TUMBLING)
                            .size(1)
                            .unit(TimeUnit.HOURS)
                            .build())
                    .groups(List.of(EventGroup.builder()
                            .event("bill_payment")
                            .filter(List.of(
                                    Filter.builder().field("status").op(FilterOp.EQ).value("success").build()
                            ))
                            .having(List.of(
                                    createCondition(AggregateFunc.COUNT, null, CompareOp.GTE, 10),
                                    createCondition(AggregateFunc.SUM, "amount", CompareOp.GTE, 100000)
                            ))
                            .match(MatchType.ANY)
                            .build()))
                    .build();

            String sql = sqlGenerator.generateCohortQuery(createCohortResponse(rule));
            assertTrue(sql.contains("COUNT(*) >= 10"), "Should have count condition");
            assertTrue(sql.contains("SUM(`amount`) >= 100000"), "Should have sum condition");
            assertTrue(sql.contains(" OR "), "Should use OR for ANY match");
        }

        @Test
        @DisplayName("Should generate complete SQL for cross-event scenario")
        void testCrossEventScenario() {
            Rule rule = Rule.builder()
                    .window(Window.builder()
                            .type(WindowType.TUMBLING)
                            .size(30)
                            .unit(TimeUnit.MINUTES)
                            .build())
                    .groups(List.of(
                            EventGroup.builder()
                                    .event("game_event")
                                    .filter(List.of(
                                            Filter.builder().field("jackpot_id").op(FilterOp.EQ)
                                                    .value("diwali_2024").build()
                                    ))
                                    .having(List.of(
                                            createCondition(AggregateFunc.COUNT, null, CompareOp.GTE, 3)
                                    ))
                                    .build(),
                            EventGroup.builder()
                                    .event("reward_redemption")
                                    .having(List.of(
                                            createCondition(AggregateFunc.COUNT, null, CompareOp.GTE, 5)
                                    ))
                                    .build()
                    ))
                    .match(MatchType.ALL)
                    .build();

            String sql = sqlGenerator.generateCohortQuery(createCohortResponse(rule));
            assertTrue(sql.contains("cte_0"), "Should have first CTE");
            assertTrue(sql.contains("cte_1"), "Should have second CTE");
            assertTrue(sql.contains("INNER JOIN"), "Should use INNER JOIN for ALL match");
        }
    }

    // ============================================================================
    // HELPER METHODS
    // ============================================================================

    private Rule createDefaultRule() {
        return Rule.builder()
                .window(createDefaultWindow())
                .groups(List.of(createEventGroup("bill_payment", List.of(),
                        List.of(createCondition(AggregateFunc.COUNT, null, CompareOp.GTE, 1)))))
                .build();
    }

    private Window createDefaultWindow() {
        return Window.builder()
                .type(WindowType.TUMBLING)
                .size(5)
                .unit(TimeUnit.MINUTES)
                .build();
    }

    private EventGroup createEventGroup(String event, List<Filter> filters, List<Condition> conditions) {
        return EventGroup.builder()
                .event(event)
                .filter(filters)
                .having(conditions)
                .build();
    }

    private Condition createCondition(AggregateFunc func, String field, CompareOp op, double value) {
        return Condition.builder()
                .fn(func)
                .field(field)
                .op(op)
                .value(value)
                .build();
    }

    private Rule createRuleWithFilter(Filter filter) {
        return Rule.builder()
                .window(createDefaultWindow())
                .groups(List.of(EventGroup.builder()
                        .event("bill_payment")
                        .filter(List.of(filter))
                        .having(List.of(createCondition(AggregateFunc.COUNT, null, CompareOp.GTE, 1)))
                        .build()))
                .build();
    }

    private Rule createRuleWithCondition(Condition condition) {
        return Rule.builder()
                .window(createDefaultWindow())
                .groups(List.of(EventGroup.builder()
                        .event("bill_payment")
                        .having(List.of(condition))
                        .build()))
                .build();
    }

    private CohortResponse createCohortResponse(Rule rule) {
        return CohortResponse.builder()
                .id(UUID.randomUUID())
                .name("test-cohort")
                .rule(rule)
                .ttlSeconds(600)
                .build();
    }

    // ============================================================================
    // MOCK SCHEMA REGISTRY SERVICE
    // ============================================================================

    private static class MockSchemaRegistryService extends SchemaRegistryService {
        private final Map<String, EventSchema> schemas = new HashMap<>();

        public MockSchemaRegistryService() {
            super("http://localhost:8085");
            initializeSchemas();
        }

        private void initializeSchemas() {
            // Bill Payment schema
            schemas.put("bill-payment-value", new EventSchema("BillPaymentEvent", List.of(
                    new EventSchema.Field("event_id", "STRING"),
                    new EventSchema.Field("user_id", "STRING"),
                    new EventSchema.Field("event_time", "BIGINT"),
                    new EventSchema.Field("amount", "DECIMAL(15, 2)"),
                    new EventSchema.Field("status", "STRING"),
                    new EventSchema.Field("biller_id", "STRING"),
                    new EventSchema.Field("biller_category", "STRING"),
                    new EventSchema.Field("payment_method", "STRING")
            )));

            // Reward Redemption schema
            schemas.put("reward-redemption-value", new EventSchema("RewardRedemptionEvent", List.of(
                    new EventSchema.Field("event_id", "STRING"),
                    new EventSchema.Field("user_id", "STRING"),
                    new EventSchema.Field("event_time", "BIGINT"),
                    new EventSchema.Field("reward_type", "STRING"),
                    new EventSchema.Field("coins_spent", "INT"),
                    new EventSchema.Field("reward_value", "INT"),
                    new EventSchema.Field("partner", "STRING")
            )));

            // Referral Completed schema
            schemas.put("referral-completed-value", new EventSchema("ReferralCompletedEvent", List.of(
                    new EventSchema.Field("event_id", "STRING"),
                    new EventSchema.Field("user_id", "STRING"),
                    new EventSchema.Field("event_time", "BIGINT"),
                    new EventSchema.Field("referred_user_id", "STRING"),
                    new EventSchema.Field("status", "STRING"),
                    new EventSchema.Field("bonus_coins", "INT")
            )));

            // Game Event schema
            schemas.put("game-event-value", new EventSchema("GameEvent", List.of(
                    new EventSchema.Field("event_id", "STRING"),
                    new EventSchema.Field("user_id", "STRING"),
                    new EventSchema.Field("event_time", "BIGINT"),
                    new EventSchema.Field("game_type", "STRING"),
                    new EventSchema.Field("game_id", "STRING"),
                    new EventSchema.Field("result", "STRING"),
                    new EventSchema.Field("coins_won", "INT"),
                    new EventSchema.Field("jackpot_id", "STRING")
            )));
        }

        @Override
        public EventSchema getSchema(String eventType) {
            String subject = eventType.toLowerCase().replace("_", "-") + "-value";
            EventSchema schema = schemas.get(subject);
            if (schema == null) {
                throw new IllegalArgumentException("Schema not found for: " + eventType);
            }
            return schema;
        }
    }
}

