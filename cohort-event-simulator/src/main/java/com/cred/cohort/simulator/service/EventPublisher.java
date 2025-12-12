package com.cred.cohort.simulator.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;

import java.util.concurrent.atomic.AtomicLong;

@Slf4j
@Service
@RequiredArgsConstructor
public class EventPublisher {

    private final KafkaTemplate<String, Object> kafkaTemplate;

    @Value("${simulator.topics.bill-payment:bill-payment}")
    private String billPaymentTopic;

    @Value("${simulator.topics.reward-redemption:reward-redemption}")
    private String rewardRedemptionTopic;

    @Value("${simulator.topics.referral:referral-completed}")
    private String referralTopic;

    @Value("${simulator.topics.game:game-event}")
    private String gameTopic;

    private final AtomicLong publishedCount = new AtomicLong(0);

    public void publishBillPayment(Object event, String userId) {
        publish(billPaymentTopic, userId, event);
    }

    public void publishRewardRedemption(Object event, String userId) {
        publish(rewardRedemptionTopic, userId, event);
    }

    public void publishReferral(Object event, String userId) {
        publish(referralTopic, userId, event);
    }

    public void publishGame(Object event, String userId) {
        publish(gameTopic, userId, event);
    }

    private void publish(String topic, String key, Object event) {
        kafkaTemplate.send(topic, key, event)
                .whenComplete((result, ex) -> {
                    if (ex != null) {
                        log.error("Failed to publish to {}: {}", topic, ex.getMessage());
                    } else {
                        long count = publishedCount.incrementAndGet();
                        if (count % 100 == 0) {
                            log.info("Published {} events total", count);
                        }
                    }
                });
    }

    public long getPublishedCount() {
        return publishedCount.get();
    }

    public void resetCount() {
        publishedCount.set(0);
    }
}

