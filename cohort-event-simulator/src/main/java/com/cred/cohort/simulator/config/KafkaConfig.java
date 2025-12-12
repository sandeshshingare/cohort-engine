package com.cred.cohort.simulator.config;

import org.apache.kafka.clients.admin.AdminClientConfig;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.serialization.StringSerializer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.core.ProducerFactory;
import org.springframework.kafka.support.serializer.JsonSerializer;

import java.util.HashMap;
import java.util.Map;

@Configuration
public class KafkaConfig {

    @Value("${spring.kafka.bootstrap-servers:localhost:9092}")
    private String bootstrapServers;

    @Bean
    public KafkaAdmin kafkaAdmin() {
        Map<String, Object> configs = new HashMap<>();
        configs.put(AdminClientConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers);
        return new KafkaAdmin(configs);
    }

    @Bean
    public NewTopic billPaymentTopic() {
        return TopicBuilder.name("bill-payment")
                .partitions(6)
                .replicas(1)
                .build();
    }

    @Bean
    public NewTopic rewardRedemptionTopic() {
        return TopicBuilder.name("reward-redemption")
                .partitions(6)
                .replicas(1)
                .build();
    }

    @Bean
    public NewTopic referralTopic() {
        return TopicBuilder.name("referral-completed")
                .partitions(6)
                .replicas(1)
                .build();
    }

    @Bean
    public NewTopic gameTopic() {
        return TopicBuilder.name("game-event")
                .partitions(6)
                .replicas(1)
                .build();
    }

    @Bean
    public NewTopic membershipChangesTopic() {
        return TopicBuilder.name("cohort-engine.membership-changes")
                .partitions(12)
                .replicas(1)
                .build();
    }

    @Bean
    public NewTopic jobCommandsTopic() {
        return TopicBuilder.name("cohort-engine.job-commands")
                .partitions(3)
                .replicas(1)
                .build();
    }

    @Bean
    public NewTopic jobStatusTopic() {
        return TopicBuilder.name("cohort-engine.job-status")
                .partitions(3)
                .replicas(1)
                .build();
    }

    @Bean
    public NewTopic cohortDeletionsTopic() {
        return TopicBuilder.name("cohort-engine.cohort-deletions")
                .partitions(3)
                .replicas(1)
                .build();
    }

    @Bean
    public ProducerFactory<String, Object> producerFactory() {
        Map<String, Object> config = new HashMap<>();
        config.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers);
        config.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        config.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, JsonSerializer.class);
        config.put(ProducerConfig.ACKS_CONFIG, "1");
        config.put(ProducerConfig.LINGER_MS_CONFIG, 5);
        config.put(ProducerConfig.BATCH_SIZE_CONFIG, 16384);
        return new DefaultKafkaProducerFactory<>(config);
    }

    @Bean
    public KafkaTemplate<String, Object> kafkaTemplate() {
        return new KafkaTemplate<>(producerFactory());
    }
}

