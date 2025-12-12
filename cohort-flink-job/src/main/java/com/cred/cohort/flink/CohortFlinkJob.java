package com.cred.cohort.flink;

import com.cred.cohort.common.dto.CohortResponse;
import com.cred.cohort.common.model.*;
import com.cred.cohort.flink.config.FlinkJobConfig;
import com.cred.cohort.flink.sql.FlinkSqlGenerator;
import lombok.extern.slf4j.Slf4j;
import org.apache.flink.streaming.api.environment.StreamExecutionEnvironment;
import org.apache.flink.table.api.EnvironmentSettings;
import org.apache.flink.table.api.bridge.java.StreamTableEnvironment;

import java.util.HashSet;
import java.util.Set;

/**
 * Production Flink job for cohort rule evaluation.
 * 
 * This job:
 * 1. Fetches cohort definition from cohort-admin service
 * 2. Fetches event schemas from Schema Registry for each event type
 * 3. Generates Flink SQL from the rule DSL
 * 4. Creates source tables for required event types
 * 5. Creates sink table for membership changes
 * 6. Executes the continuous query
 */
@Slf4j
public class CohortFlinkJob {

    public static void main(String[] args) throws Exception {
        FlinkJobConfig config = FlinkJobConfig.fromArgs(args);
        
        log.info("=== Cohort Flink Job Starting ===");
        log.info("Cohort ID: {}", config.getCohortId());
        log.info("Admin Service: {}", config.getAdminServiceUrl());
        log.info("Kafka: {}", config.getKafkaBootstrapServers());
        log.info("Schema Registry: {}", config.getSchemaRegistryUrl());

        // Fetch cohort definition
        CohortAdminClient adminClient = new CohortAdminClient(config.getAdminServiceUrl());
        CohortResponse cohort;
        try {
            cohort = adminClient.getCohort(config.getCohortId());
        } catch (Exception e) {
            log.error("Failed to fetch cohort definition: {}", config.getCohortId(), e);
            throw new RuntimeException("Failed to fetch cohort definition: " + config.getCohortId(), e);
        }
        
        if (cohort == null) {
            throw new IllegalArgumentException("Cohort not found: " + config.getCohortId());
        }
        
        if (cohort.getRule() == null) {
            throw new IllegalArgumentException("Cohort rule is null for cohort: " + config.getCohortId());
        }
        
        log.info("Loaded cohort: {} - {}", cohort.getName(), cohort.getDescription());
        log.info("TTL: {} seconds", cohort.getTtlSeconds());

        // Setup Flink environment
        StreamExecutionEnvironment env = StreamExecutionEnvironment.getExecutionEnvironment();
        env.enableCheckpointing(config.getCheckpointInterval());
        env.setParallelism(config.getParallelism());
        
        EnvironmentSettings settings = EnvironmentSettings.newInstance()
                .inStreamingMode()
                .build();
        
        StreamTableEnvironment tableEnv = StreamTableEnvironment.create(env, settings);

        // Initialize SQL generator (fetches schemas from Schema Registry)
        FlinkSqlGenerator sqlGenerator = new FlinkSqlGenerator(config);

        // Validate rule fields against schemas
        log.info("Validating rule against event schemas...");
        sqlGenerator.validateRuleAgainstSchema(cohort.getRule());
        log.info("Rule validation passed");

        // Collect unique event types from the rule
        Set<String> eventTypes = new HashSet<>();
        for (EventGroup group : cohort.getRule().getGroups()) {
            eventTypes.add(group.getEvent());
        }

        // Register source tables for each event type
        for (String eventType : eventTypes) {
            String createTableSql = sqlGenerator.generateSourceTable(eventType);
            log.info("Creating source table for event type: {}", eventType);
            log.debug("DDL:\n{}", createTableSql);
            tableEnv.executeSql(createTableSql);
        }

        // Create sink table for membership events
        String sinkTableSql = sqlGenerator.generateSinkTable();
        log.info("Creating sink table for membership events");
        log.debug("DDL:\n{}", sinkTableSql);
        tableEnv.executeSql(sinkTableSql);

        // Generate and execute the cohort query
        String cohortQuery = sqlGenerator.generateCohortQuery(cohort);
        log.info("Generated cohort query:\n{}", cohortQuery);

        // Create INSERT statement
        String insertSql = sqlGenerator.generateInsertStatement(cohort, cohortQuery);
        log.info("Executing insert statement:\n{}", insertSql);
        
        tableEnv.executeSql(insertSql);

        log.info("=== Cohort job started: {} ===", cohort.getName());
    }
}
