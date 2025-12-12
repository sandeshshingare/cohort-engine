package com.cred.cohort.flink.config;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class FlinkJobConfig {

    private String cohortId;
    private String adminServiceUrl;
    private String kafkaBootstrapServers;
    private String schemaRegistryUrl;
    private String membershipTopic;
    private String consumerGroupPrefix;
    private int checkpointInterval;
    private int parallelism;

    public static FlinkJobConfig fromArgs(String[] args) {
        FlinkJobConfigBuilder builder = FlinkJobConfig.builder()
                .checkpointInterval(30_000)
                .parallelism(2)
                .membershipTopic("cohort-engine.membership-changes")
                .consumerGroupPrefix("cohort-flink");

        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--cohort-id":
                    builder.cohortId(args[++i]);
                    break;
                case "--admin-service-url":
                    builder.adminServiceUrl(args[++i]);
                    break;
                case "--kafka-bootstrap-servers":
                    builder.kafkaBootstrapServers(args[++i]);
                    break;
                case "--schema-registry-url":
                    builder.schemaRegistryUrl(args[++i]);
                    break;
                case "--membership-topic":
                    builder.membershipTopic(args[++i]);
                    break;
                case "--checkpoint-interval":
                    builder.checkpointInterval(Integer.parseInt(args[++i]));
                    break;
                case "--parallelism":
                    builder.parallelism(Integer.parseInt(args[++i]));
                    break;
            }
        }

        FlinkJobConfig config = builder.build();

        // Environment variable fallbacks
        if (config.getCohortId() == null) {
            config.setCohortId(getEnv("COHORT_ID", null));
        }
        if (config.getAdminServiceUrl() == null) {
            config.setAdminServiceUrl(getEnv("ADMIN_SERVICE_URL", "http://cohort-admin:8080"));
        }
        if (config.getKafkaBootstrapServers() == null) {
            config.setKafkaBootstrapServers(getEnv("KAFKA_BOOTSTRAP_SERVERS", "kafka:29092"));
        }
        if (config.getSchemaRegistryUrl() == null) {
            config.setSchemaRegistryUrl(getEnv("SCHEMA_REGISTRY_URL", "http://schema-registry:8085"));
        }

        // Validation
        if (config.getCohortId() == null || config.getCohortId().isEmpty()) {
            throw new IllegalArgumentException("cohort-id is required (--cohort-id or COHORT_ID env)");
        }

        return config;
    }

    private static String getEnv(String key, String defaultValue) {
        String value = System.getenv(key);
        return (value != null && !value.isEmpty()) ? value : defaultValue;
    }

    public String getConsumerGroup() {
        return consumerGroupPrefix + "-" + cohortId;
    }
}
