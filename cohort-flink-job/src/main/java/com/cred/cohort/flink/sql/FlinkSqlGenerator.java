package com.cred.cohort.flink.sql;

import com.cred.cohort.common.dto.CohortResponse;
import com.cred.cohort.common.model.*;
import com.cred.cohort.flink.config.FlinkJobConfig;
import com.cred.cohort.flink.schema.EventSchema;
import com.cred.cohort.flink.schema.SchemaRegistryService;
import lombok.extern.slf4j.Slf4j;

import java.util.List;
import java.util.stream.Collectors;

/**
 * Generates Flink SQL from cohort rule definitions.
 * 
 * Dynamically fetches event schemas from Schema Registry to generate
 * appropriate CREATE TABLE statements for each event type.
 * 
 * Supports:
 * - Single and multi-event group rules
 * - Tumbling, sliding, and session windows
 * - ALL/ANY match semantics
 * - Filter and aggregate conditions
 */
@Slf4j
public class FlinkSqlGenerator {

    private final FlinkJobConfig config;
    private final SchemaRegistryService schemaService;

    public FlinkSqlGenerator(FlinkJobConfig config) {
        this.config = config;
        this.schemaService = new SchemaRegistryService(config.getSchemaRegistryUrl());
    }

    // Constructor for testing with mock schema service
    public FlinkSqlGenerator(FlinkJobConfig config, SchemaRegistryService schemaService) {
        this.config = config;
        this.schemaService = schemaService;
    }

    /**
     * Generate CREATE TABLE DDL for a Kafka source.
     * Schema is fetched dynamically from Schema Registry.
     */
    public String generateSourceTable(String eventType) {
        String tableName = toTableName(eventType);
        String topic = toTopicName(eventType);

        // Fetch schema from Schema Registry
        EventSchema schema = schemaService.getSchema(eventType);
        log.info("Fetched schema for {}: {} fields", eventType, schema.getFields().size());

        // Validate required fields
        if (!schema.hasRequiredFields()) {
            log.warn("Schema for {} missing required fields (event_id, user_id, event_time)", eventType);
        }

        // Generate column definitions from schema
        // event_time is ensured to be BIGINT in EventSchema.toFlinkColumns() for TO_TIMESTAMP_LTZ compatibility
        String columns = schema.toFlinkColumns();

        return String.format("""
                CREATE TABLE %s (
                %s,
                    row_time AS TO_TIMESTAMP_LTZ(event_time, 3),
                    proc_time AS PROCTIME(),
                    WATERMARK FOR row_time AS row_time - INTERVAL '5' SECOND
                ) WITH (
                    'connector' = 'kafka',
                    'topic' = '%s',
                    'properties.bootstrap.servers' = '%s',
                    'properties.group.id' = '%s',
                    'scan.startup.mode' = 'latest-offset',
                    'format' = 'json',
                    'json.fail-on-missing-field' = 'false',
                    'json.ignore-parse-errors' = 'true'
                )
                """,
                tableName,
                columns,
                topic,
                config.getKafkaBootstrapServers(),
                config.getConsumerGroup()
        );
    }

    /**
     * Generate CREATE TABLE DDL for membership events sink.
     */
    public String generateSinkTable() {
        return String.format("""
                CREATE TABLE membership_sink (
                    user_id STRING,
                    cohort_id STRING,
                    event_timestamp BIGINT,
                    ttl_seconds INT,
                    action STRING,
                    PRIMARY KEY (user_id, cohort_id) NOT ENFORCED
                ) WITH (
                    'connector' = 'upsert-kafka',
                    'topic' = '%s',
                    'properties.bootstrap.servers' = '%s',
                    'key.format' = 'json',
                    'value.format' = 'json'
                )
                """,
                config.getMembershipTopic(),
                config.getKafkaBootstrapServers()
        );
    }

    /**
     * Validate that all fields referenced in the rule exist in the event schema.
     */
    public void validateRuleAgainstSchema(Rule rule) {
        for (EventGroup group : rule.getGroups()) {
            String eventType = group.getEvent();
            EventSchema schema = schemaService.getSchema(eventType);

            // Validate filter fields
            if (group.getFilter() != null) {
                for (Filter filter : group.getFilter()) {
                    if (!schema.hasField(filter.getField())) {
                        throw new IllegalArgumentException(
                                String.format("Field '%s' not found in schema for event '%s'",
                                        filter.getField(), eventType));
                    }
                }
            }

            // Validate aggregate fields
            if (group.getHaving() != null) {
                for (Condition condition : group.getHaving()) {
                    if (condition.getField() != null && !schema.hasField(condition.getField())) {
                        throw new IllegalArgumentException(
                                String.format("Field '%s' not found in schema for event '%s'",
                                        condition.getField(), eventType));
                    }
                }
            }
        }
    }

    /**
     * Generate the cohort query from rule definition.
     */
    public String generateCohortQuery(CohortResponse cohort) {
        Rule rule = cohort.getRule();
        List<EventGroup> groups = rule.getGroups();

        if (groups.size() == 1) {
            return generateSingleGroupQuery(groups.get(0), rule.getWindow());
        } else {
            return generateMultiGroupQuery(groups, rule.getWindow(), rule.getMatch());
        }
    }

    /**
     * Generate INSERT statement for the cohort.
     */
    public String generateInsertStatement(CohortResponse cohort, String selectQuery) {
        Integer ttl = cohort.getTtlSeconds();
        int ttlValue = ttl != null ? ttl : -1;

        return String.format("""
                INSERT INTO membership_sink
                SELECT
                    user_id,
                    '%s' AS cohort_id,
                    CAST(UNIX_TIMESTAMP() * 1000 AS BIGINT) AS event_timestamp,
                    %d AS ttl_seconds,
                    'ADD' AS action
                FROM (%s)
                """,
                cohort.getId().toString(),
                ttlValue,
                selectQuery
        );
    }

    private String generateSingleGroupQuery(EventGroup group, Window window) {
        String tableName = toTableName(group.getEvent());
        String filterClause = generateWhereClause(group.getFilter());
        String havingClause = generateHavingClause(group.getHaving(), group.getMatch());

        // For SESSION windows, wrap table reference in a CTE to avoid scalar query interpretation
        // This is a workaround for Flink's SESSION window function syntax requirements
        if (window.getType() == WindowType.SESSION) {
            return String.format("""
                    WITH source_table AS (
                        SELECT * FROM %s%s
                    )
                    SELECT
                        user_id,
                        window_start,
                        window_end
                    FROM TABLE(
                        %s(TABLE source_table, DESCRIPTOR(row_time), %s)
                    )
                    GROUP BY user_id, window_start, window_end
                    %s
                    """,
                    tableName,
                    filterClause.isEmpty() ? "" : " WHERE " + filterClause,
                    getWindowFunction(window),
                    getWindowSize(window),
                    havingClause.isEmpty() ? "" : "HAVING " + havingClause
            );
        } else {
            return String.format("""
                    SELECT
                        user_id,
                        window_start,
                        window_end
                    FROM TABLE(
                        %s(TABLE %s, DESCRIPTOR(row_time), %s)
                    )
                    %s
                    GROUP BY user_id, window_start, window_end
                    %s
                    """,
                    getWindowFunction(window),
                    tableName,
                    getWindowSize(window),
                    filterClause.isEmpty() ? "" : "WHERE " + filterClause,
                    havingClause.isEmpty() ? "" : "HAVING " + havingClause
            );
        }
    }

    private String generateMultiGroupQuery(List<EventGroup> groups, Window window, MatchType match) {
        StringBuilder sb = new StringBuilder();
        sb.append("WITH\n");

        // Generate CTE for each group
        for (int i = 0; i < groups.size(); i++) {
            EventGroup group = groups.get(i);
            String cteName = "cte_" + i;
            String groupQuery = generateSingleGroupQuery(group, window);

            sb.append(String.format("%s AS (\n%s\n)", cteName, groupQuery));
            if (i < groups.size() - 1) {
                sb.append(",\n");
            }
        }
        sb.append("\n");

        // Join CTEs based on match type
        if (match == MatchType.ALL) {
            // INNER JOIN - user must qualify in ALL groups
            sb.append("SELECT cte_0.user_id, cte_0.window_start, cte_0.window_end\n");
            sb.append("FROM cte_0\n");
            for (int i = 1; i < groups.size(); i++) {
                sb.append(String.format(
                        "INNER JOIN cte_%d ON cte_0.user_id = cte_%d.user_id " +
                                "AND cte_0.window_start = cte_%d.window_start\n",
                        i, i, i
                ));
            }
        } else {
            // UNION - user qualifies in ANY group
            sb.append("SELECT DISTINCT user_id, window_start, window_end FROM (\n");
            for (int i = 0; i < groups.size(); i++) {
                sb.append(String.format("  SELECT user_id, window_start, window_end FROM cte_%d", i));
                if (i < groups.size() - 1) {
                    sb.append("\n  UNION ALL\n");
                }
            }
            sb.append("\n)");
        }

        return sb.toString();
    }

    private String getWindowFunction(Window window) {
        return switch (window.getType()) {
            case TUMBLING -> "TUMBLE";
            case SLIDING -> "HOP";
            case SESSION -> "SESSION";
        };
    }

    private String getWindowSize(Window window) {
        String interval = "INTERVAL '" + window.getSize() + "' " + toSqlTimeUnit(window.getUnit());

        return switch (window.getType()) {
            case TUMBLING -> interval;
            case SLIDING -> {
                String slide = "INTERVAL '" + window.getSlide() + "' " + toSqlTimeUnit(window.getUnit());
                yield slide + ", " + interval;
            }
            case SESSION -> interval;
        };
    }

    private String generateWhereClause(List<Filter> filters) {
        if (filters == null || filters.isEmpty()) {
            return "";
        }

        return filters.stream()
                .map(this::filterToSql)
                .collect(Collectors.joining(" AND "));
    }

    private String filterToSql(Filter filter) {
        String field = escapeColumnName(filter.getField());
        FilterOp op = filter.getOp();

        if (op == FilterOp.IS_NULL) {
            return field + " IS NULL";
        }
        if (op == FilterOp.IS_NOT_NULL) {
            return field + " IS NOT NULL";
        }

        Object value = filter.getValue();
        String valueStr = formatValue(value);

        if (op == FilterOp.IN || op == FilterOp.NOT_IN) {
            if (value instanceof List) {
                valueStr = ((List<?>) value).stream()
                        .map(this::formatValue)
                        .collect(Collectors.joining(", ", "(", ")"));
            }
        }

        return field + " " + op.toSql() + " " + valueStr;
    }

    /**
     * Escape column name with backticks to avoid reserved keyword conflicts.
     * Also validates column name to prevent injection.
     */
    private String escapeColumnName(String name) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Column name cannot be null or blank");
        }
        
        // Validate column name - allow alphanumeric, underscore, dot (for nested fields)
        // This prevents injection of SQL keywords or operators
        if (!name.matches("^[a-zA-Z0-9_\\.]+$")) {
            throw new IllegalArgumentException(
                "Invalid column name: " + name + ". Only alphanumeric, underscore, and dot allowed.");
        }
        
        // Escape backticks in name (rare but possible in some schemas)
        String escaped = name.replace("`", "``");
        return "`" + escaped + "`";
    }

    private String generateHavingClause(List<Condition> conditions, MatchType match) {
        if (conditions == null || conditions.isEmpty()) {
            return "";
        }

        String connector = (match == MatchType.ALL) ? " AND " : " OR ";

        return conditions.stream()
                .map(this::conditionToSql)
                .collect(Collectors.joining(connector));
    }

    private String conditionToSql(Condition condition) {
        String field = condition.getField() != null ? escapeColumnName(condition.getField()) : null;
        String aggregate = condition.getFn().toSql(field);
        String op = condition.getOp().toSql();
        return aggregate + " " + op + " " + condition.getValue();
    }

    /**
     * Format and escape value for SQL.
     * Prevents SQL injection by escaping single quotes in string values.
     */
    private String formatValue(Object value) {
        if (value == null) {
            return "NULL";
        }
        
        if (value instanceof String) {
            // Escape single quotes by doubling them (SQL standard)
            String escaped = ((String) value).replace("'", "''");
            // Also escape backslashes to prevent escape sequence attacks
            escaped = escaped.replace("\\", "\\\\");
            return "'" + escaped + "'";
        }
        
        if (value instanceof Number) {
            return String.valueOf(value);
        }
        
        if (value instanceof Boolean) {
            return ((Boolean) value) ? "TRUE" : "FALSE";
        }
        
        // For other types, convert to string and escape
        String strValue = String.valueOf(value);
        String escaped = strValue.replace("'", "''").replace("\\", "\\\\");
        return "'" + escaped + "'";
    }

    private String toTableName(String eventType) {
        return "source_" + eventType.toLowerCase().replace("-", "_").replace(".", "_");
    }

    private String toTopicName(String eventType) {
        return eventType.toLowerCase().replace("_", "-");
    }

    private String toSqlTimeUnit(TimeUnit unit) {
        return switch (unit) {
            case SECONDS -> "SECOND";
            case MINUTES -> "MINUTE";
            case HOURS -> "HOUR";
            case DAYS -> "DAY";
        };
    }
}
