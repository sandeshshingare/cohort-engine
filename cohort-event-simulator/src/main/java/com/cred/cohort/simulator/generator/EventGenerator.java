package com.cred.cohort.simulator.generator;

import com.cred.cohort.simulator.model.*;
import com.github.javafaker.Faker;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

@Component
public class EventGenerator {

    private final Faker faker = new Faker();
    private final Random random = new Random();

    // Pool of users (some will be "power users" generating more events)
    private final List<String> userPool = new ArrayList<>();
    private final List<String> powerUsers = new ArrayList<>();

    private static final String[] BILLER_CATEGORIES = {"electricity", "mobile", "broadband", "water", "gas", "credit_card"};
    private static final String[] PAYMENT_METHODS = {"upi", "card", "netbanking", "wallet"};
    private static final String[] REWARD_TYPES = {"voucher", "cashback", "coins", "subscription"};
    private static final String[] PARTNERS = {"amazon", "flipkart", "swiggy", "zomato", "uber", "ola"};
    private static final String[] GAME_TYPES = {"jackpot_spin", "scratch_card"};
    private static final String[] JACKPOT_IDS = {"daily_spin", "mega_jackpot", "diwali_2024", "weekly_bonus"};

    public EventGenerator() {
        // Initialize user pool
        for (int i = 1; i <= 1000; i++) {
            userPool.add("user_" + String.format("%05d", i));
        }
        // 5% are power users
        for (int i = 0; i < 50; i++) {
            powerUsers.add(userPool.get(i));
        }
    }

    public String getRandomUser() {
        // 30% chance to pick a power user (they generate more events)
        if (random.nextDouble() < 0.3 && !powerUsers.isEmpty()) {
            return powerUsers.get(random.nextInt(powerUsers.size()));
        }
        return userPool.get(random.nextInt(userPool.size()));
    }

    public BillPaymentEvent generateBillPayment() {
        String userId = getRandomUser();
        boolean isPowerUser = powerUsers.contains(userId);

        // Power users have higher amounts
        BigDecimal amount;
        if (isPowerUser) {
            amount = BigDecimal.valueOf(ThreadLocalRandom.current().nextDouble(10000, 100000))
                    .setScale(2, RoundingMode.HALF_UP);
        } else {
            amount = BigDecimal.valueOf(ThreadLocalRandom.current().nextDouble(100, 20000))
                    .setScale(2, RoundingMode.HALF_UP);
        }

        // 95% success rate
        String status = random.nextDouble() < 0.95 ? "success" : "failed";

        return BillPaymentEvent.builder()
                .eventId(UUID.randomUUID().toString())
                .userId(userId)
                .eventTime(System.currentTimeMillis())
                .amount(amount)
                .status(status)
                .billerId("biller_" + random.nextInt(100))
                .billerCategory(BILLER_CATEGORIES[random.nextInt(BILLER_CATEGORIES.length)])
                .paymentMethod(PAYMENT_METHODS[random.nextInt(PAYMENT_METHODS.length)])
                .build();
    }

    public RewardRedemptionEvent generateRewardRedemption() {
        int coinsSpent = (random.nextInt(10) + 1) * 100;

        return RewardRedemptionEvent.builder()
                .eventId(UUID.randomUUID().toString())
                .userId(getRandomUser())
                .eventTime(System.currentTimeMillis())
                .rewardType(REWARD_TYPES[random.nextInt(REWARD_TYPES.length)])
                .coinsSpent(coinsSpent)
                .rewardValue(coinsSpent / 10)
                .partner(PARTNERS[random.nextInt(PARTNERS.length)])
                .build();
    }

    public ReferralEvent generateReferral() {
        String referrerId = getRandomUser();
        String referredId = "user_new_" + UUID.randomUUID().toString().substring(0, 8);

        // 80% completion rate
        String status = random.nextDouble() < 0.8 ? "completed" : "pending";
        int bonusCoins = status.equals("completed") ? 500 : 0;

        return ReferralEvent.builder()
                .eventId(UUID.randomUUID().toString())
                .userId(referrerId)
                .eventTime(System.currentTimeMillis())
                .referredUserId(referredId)
                .status(status)
                .bonusCoins(bonusCoins)
                .build();
    }

    public GameEvent generateGameEvent() {
        String gameType = GAME_TYPES[random.nextInt(GAME_TYPES.length)];
        boolean isWin = random.nextDouble() < 0.3; // 30% win rate

        return GameEvent.builder()
                .eventId(UUID.randomUUID().toString())
                .userId(getRandomUser())
                .eventTime(System.currentTimeMillis())
                .gameType(gameType)
                .gameId("game_" + UUID.randomUUID().toString().substring(0, 8))
                .result(isWin ? "win" : "lose")
                .coinsWon(isWin ? (random.nextInt(100) + 1) * 10 : 0)
                .jackpotId(gameType.equals("jackpot_spin") ? JACKPOT_IDS[random.nextInt(JACKPOT_IDS.length)] : null)
                .build();
    }

    // Generate burst of events for a specific user (to trigger cohort entry)
    public List<BillPaymentEvent> generatePaymentBurst(String userId, int count, BigDecimal minAmount) {
        List<BillPaymentEvent> events = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            BigDecimal amount = minAmount.add(
                    BigDecimal.valueOf(ThreadLocalRandom.current().nextDouble(0, 10000))
                            .setScale(2, RoundingMode.HALF_UP)
            );

            events.add(BillPaymentEvent.builder()
                    .eventId(UUID.randomUUID().toString())
                    .userId(userId)
                    .eventTime(System.currentTimeMillis())
                    .amount(amount)
                    .status("success")
                    .billerId("biller_" + random.nextInt(100))
                    .billerCategory(BILLER_CATEGORIES[random.nextInt(BILLER_CATEGORIES.length)])
                    .paymentMethod(PAYMENT_METHODS[random.nextInt(PAYMENT_METHODS.length)])
                    .build());
        }
        return events;
    }

    public List<GameEvent> generateGameBurst(String userId, String gameType, int count) {
        List<GameEvent> events = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            events.add(GameEvent.builder()
                    .eventId(UUID.randomUUID().toString())
                    .userId(userId)
                    .eventTime(System.currentTimeMillis())
                    .gameType(gameType)
                    .gameId("game_" + UUID.randomUUID().toString().substring(0, 8))
                    .result(random.nextDouble() < 0.3 ? "win" : "lose")
                    .coinsWon(random.nextInt(100) * 10)
                    .jackpotId(gameType.equals("jackpot_spin") ? "diwali_2024" : null)
                    .build());
        }
        return events;
    }
}

