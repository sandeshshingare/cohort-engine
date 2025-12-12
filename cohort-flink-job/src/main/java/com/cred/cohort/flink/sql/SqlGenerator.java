package com.cred.cohort.flink.sql;

import com.cred.cohort.common.model.*;
import com.cred.cohort.flink.config.FlinkJobConfig;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Generates Flink SQL from cohort rule definitions.
 */
@Slf4j
@RequiredArgsConstructor
public class SqlGenerator {

    private final FlinkJobConfig config;

    /**
     * Get all event types required by the rule.
     */
    public Set<String> getRequiredEventTypes(Rule rule) {
        return rule.getGroups().stream()
            .map(EventGroup::getEvent)
            .collect(Collectors.toSet());
    }

    /**
     * Generate CREATE TABLE DDL for a Kafka source.
     */
    public String generateSourceTableDdl(String eventType) {
        String tableName = sanitizeTableName(eventType);
        String topic = eventType.replace("_", "-"); // Convention: topic names use hyphens
        
        return String.format("""
            CREATE TABLE %s (
                event_id STRING,
                user_id STRING,
                event_time TIMESTAMP(3),
                -- Additional fields loaded dynamically from schema
                WATERMARK FOR event_time AS event_time - INTERVAL '5' SECOND
            ) WITH (
                'connector' = 'kafka',
                'topic' = '%s',
                'properties.bootstrap.servers' = '%s',
                'properties.group.id' = 'cohort-%s',
                'scan.startup.mode' = 'earliest-offset',
                'format' = 'avro-confluent',
                'avro-confluent.url' = '%s'
            )
            """,
            tableName,
            topic,
            config.getKafkaBootstrapServers(),
            config.getCohortId(),
            config.getSchemaRegistryUrl()
        );
    }

    /**
     * Generate CREATE TABLE DDL for membership events sink.
     */
    public String generateSinkTableDdl() {
        return String.format("""
            CREATE TABLE membership_events (
                user_id STRING,
                cohort_id STRING,
                event_timestamp BIGINT,
                ttl_seconds INT
            ) WITH (
                'connector' = 'kafka',
                'topic' = '%s',
                'properties.bootstrap.servers' = '%s',
                'format' = 'json'
            )
            """,
            config.getMembershipTopic(),
            config.getKafkaBootstrapServers()
        );
    }

    /**
     * Generate the main cohort query from rule definition.
     */
    public String generateCohortQuery(CohortDefinition cohort) {
        Rule rule = cohort.getRule();
        List<EventGroup> groups = rule.getGroups();

        if (groups.size() == 1) {
            return generateSingleGroupQuery(groups.get(0), rule.getWindow());
        } else {
            return generateMultiGroupQuery(groups, rule.getWindow(), rule.getMatch());
        }
    }

    private String generateSingleGroupQuery(EventGroup group, Window window) {
        String tableName = sanitizeTableName(group.getEvent());
        String windowClause = generateWindowClause(window);
        String filterClause = generateFilterClause(group.getFilter());
        String havingClause = generateHavingClause(group.getHaving(), group.getMatch());

        return String.format("""
            SELECT 
                user_id,
                %s AS window_start
            FROM %s
            %s
            GROUP BY user_id, %s
            %s
            """,
            getWindowStartExpr(window),
            tableName,
            filterClause.isEmpty() ? "" : "WHERE " + filterClause,
            windowClause,
            havingClause.isEmpty() ? "" : "HAVING " + havingClause
        );
    }

    private String generateMultiGroupQuery(List<EventGroup> groups, Window window, MatchType match) {
        StringBuilder sb = new StringBuilder();
        
        // Generate CTE for each group
        sb.append("WITH\n");
        for (int i = 0; i < groups.size(); i++) {
            EventGroup group = groups.get(i);
            String cteName = "group_" + i;
            String groupQuery = generateSingleGroupQuery(group, window);
            
            sb.append(cteName).append(" AS (\n").append(groupQuery).append(")");
            if (i < groups.size() - 1) {
                sb.append(",\n");
            }
        }
        sb.append("\n");

        // Join CTEs based on match type
        if (match == MatchType.ALL) {
            // INNER JOIN all groups
            sb.append("SELECT g0.user_id, g0.window_start\n");
            sb.append("FROM group_0 g0\n");
            for (int i = 1; i < groups.size(); i++) {
                sb.append(String.format(
                    "INNER JOIN group_%d g%d ON g0.user_id = g%d.user_id AND g0.window_start = g%d.window_start\n",
                    i, i, i, i
                ));
            }
        } else {
            // UNION ALL for ANY match
            sb.append("SELECT DISTINCT user_id, window_start FROM (\n");
            for (int i = 0; i < groups.size(); i++) {
                sb.append("SELECT user_id, window_start FROM group_").append(i);
                if (i < groups.size() - 1) {
                    sb.append("\nUNION ALL\n");
                }
            }
            sb.append("\n)");
        }

        return sb.toString();
    }

    private String generateWindowClause(Window window) {
        String interval = window.getSize() + " " + window.getUnit().getValue().toUpperCase();
        
        return switch (window.getType()) {
            case TUMBLING -> String.format("TUMBLE(event_time, INTERVAL '%s')", interval);
            case SLIDING -> {
                String slideInterval = window.getSlide() + " " + window.getUnit().getValue().toUpperCase();
                yield String.format("HOP(event_time, INTERVAL '%s', INTERVAL '%s')", slideInterval, interval);
            }
            case SESSION -> String.format("SESSION(event_time, INTERVAL '%s')", interval);
        };
    }

    private String getWindowStartExpr(Window window) {
        return switch (window.getType()) {
            case TUMBLING -> "TUMBLE_START(event_time, INTERVAL '" + 
                window.getSize() + " " + window.getUnit().getValue().toUpperCase() + "')";
            case SLIDING -> "HOP_START(event_time, INTERVAL '" + 
                window.getSlide() + " " + window.getUnit().getValue().toUpperCase() + "', INTERVAL '" +
                window.getSize() + " " + window.getUnit().getValue().toUpperCase() + "')";
            case SESSION -> "SESSION_START(event_time, INTERVAL '" + 
                window.getSize() + " " + window.getUnit().getValue().toUpperCase() + "')";
        };
    }

    private String generateFilterClause(List<Filter> filters) {
        if (filters == null || filters.isEmpty()) {
            return "";
        }

        return filters.stream()
            .map(this::filterToSql)
            .collect(Collectors.joining(" AND "));
    }

    private String filterToSql(Filter filter) {
        String field = filter.getField();
        String op = filter.getOp().toSql();
        
        if (filter.getOp() == FilterOp.IS_NULL || filter.getOp() == FilterOp.IS_NOT_NULL) {
            return field + " " + op;
        }

        Object value = filter.getValue();
        String valueStr;
        
        if (value instanceof String) {
            valueStr = "'" + value + "'";
        } else if (value instanceof List) {
            valueStr = ((List<?>) value).stream()
                .map(v -> v instanceof String ? "'" + v + "'" : v.toString())
                .collect(Collectors.joining(", ", "(", ")"));
        } else {
            valueStr = value.toString();
        }

        return field + " " + op + " " + valueStr;
    }

    private String generateHavingClause(List<Condition> conditions, MatchType match) {
        if (conditions == null || conditions.isEmpty()) {
            return "";
        }

        String connector = match == MatchType.ALL ? " AND " : " OR ";

        return conditions.stream()
            .map(this::conditionToSql)
            .collect(Collectors.joining(connector));
    }

    private String conditionToSql(Condition condition) {
        String aggregate = condition.getFn().toSql(condition.getField());
        String op = condition.getOp().toSql();
        return aggregate + " " + op + " " + condition.getValue();
    }

    private String sanitizeTableName(String eventType) {
        return eventType.toLowerCase().replace("-", "_");
    }
}

