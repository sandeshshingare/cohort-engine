package com.cred.cohort.simulator.service;

import com.cred.cohort.simulator.generator.EventGenerator;
import com.cred.cohort.simulator.model.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

@Slf4j
@Service
@RequiredArgsConstructor
public class SimulatorService {

    private final EventGenerator eventGenerator;
    private final EventPublisher eventPublisher;

    private final AtomicBoolean running = new AtomicBoolean(false);
    private volatile int eventsPerSecond = 10; // volatile for visibility across threads

    public void start() {
        running.set(true);
        log.info("Simulator started - generating {} events/second", eventsPerSecond);
    }

    public void stop() {
        running.set(false);
        log.info("Simulator stopped");
    }

    public boolean isRunning() {
        return running.get();
    }

    public void setEventsPerSecond(int eps) {
        this.eventsPerSecond = eps;
        log.info("Events per second set to: {}", eps);
    }

    public int getEventsPerSecond() {
        return eventsPerSecond;
    }

    @Scheduled(fixedRate = 1000)
    public void generateEvents() {
        if (!running.get()) {
            return;
        }

        for (int i = 0; i < eventsPerSecond; i++) {
            generateRandomEvent();
        }
    }

    private void generateRandomEvent() {
        double rand = Math.random();

        if (rand < 0.5) {
            // 50% bill payments
            BillPaymentEvent event = eventGenerator.generateBillPayment();
            eventPublisher.publishBillPayment(event, event.getUserId());
        } else if (rand < 0.7) {
            // 20% game events
            GameEvent event = eventGenerator.generateGameEvent();
            eventPublisher.publishGame(event, event.getUserId());
        } else if (rand < 0.9) {
            // 20% reward redemptions
            RewardRedemptionEvent event = eventGenerator.generateRewardRedemption();
            eventPublisher.publishRewardRedemption(event, event.getUserId());
        } else {
            // 10% referrals
            ReferralEvent event = eventGenerator.generateReferral();
            eventPublisher.publishReferral(event, event.getUserId());
        }
    }

    /**
     * Trigger a burst of events for a user to test cohort entry.
     */
    public void triggerPowerPayerBurst(String userId) {
        log.info("Triggering power-payer burst for user: {}", userId);

        // Generate 4 high-value payments quickly
        List<BillPaymentEvent> events = eventGenerator.generatePaymentBurst(
                userId, 4, BigDecimal.valueOf(15000)
        );

        for (BillPaymentEvent event : events) {
            eventPublisher.publishBillPayment(event, event.getUserId());
        }

        log.info("Power-payer burst complete: {} payments totaling {}",
                events.size(),
                events.stream().map(BillPaymentEvent::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add));
    }

    /**
     * Trigger game event burst for testing.
     */
    public void triggerGameBurst(String userId, String gameType, int count) {
        log.info("Triggering game burst for user: {}, type: {}, count: {}", userId, gameType, count);

        List<GameEvent> events = eventGenerator.generateGameBurst(userId, gameType, count);
        for (GameEvent event : events) {
            eventPublisher.publishGame(event, event.getUserId());
        }

        log.info("Game burst complete: {} events", events.size());
    }

    public SimulatorStats getStats() {
        return SimulatorStats.builder()
                .running(running.get())
                .eventsPerSecond(eventsPerSecond)
                .totalPublished(eventPublisher.getPublishedCount())
                .build();
    }

    @lombok.Data
    @lombok.Builder
    public static class SimulatorStats {
        private boolean running;
        private int eventsPerSecond;
        private long totalPublished;
    }
}

