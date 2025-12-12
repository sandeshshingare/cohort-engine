package com.cred.cohort.admin.controller;

import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * Provides event schema information for the UI.
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/events")
public class EventSchemaController {

    // Static event definitions - in production, fetch from Schema Registry
    private static final Map<String, EventInfo> EVENTS = Map.of(
        "bill_payment", new EventInfo("bill_payment", "Bill Payment", List.of(
            new FieldInfo("amount", "DECIMAL", "Payment amount"),
            new FieldInfo("status", "STRING", "Payment status: success, failed, pending"),
            new FieldInfo("biller_id", "STRING", "Biller identifier"),
            new FieldInfo("category", "STRING", "Bill category")
        )),
        "game_event", new EventInfo("game_event", "Game Event", List.of(
            new FieldInfo("game_type", "STRING", "Type: jackpot_spin, scratch_card"),
            new FieldInfo("game_id", "STRING", "Game instance identifier"),
            new FieldInfo("result", "STRING", "Result: win, lose"),
            new FieldInfo("coins_won", "INT", "Coins won"),
            new FieldInfo("jackpot_id", "STRING", "Jackpot campaign identifier (nullable)")
        )),
        "reward_redemption", new EventInfo("reward_redemption", "Reward Redemption", List.of(
            new FieldInfo("reward_type", "STRING", "Type: cashback, voucher, coins"),
            new FieldInfo("reward_id", "STRING", "Reward identifier"),
            new FieldInfo("points_used", "INT", "Points redeemed"),
            new FieldInfo("value", "DECIMAL", "Redemption value")
        )),
        "referral_completed", new EventInfo("referral_completed", "Referral Completed", List.of(
            new FieldInfo("referral_code", "STRING", "Referral code used"),
            new FieldInfo("referred_user_id", "STRING", "Referred user ID"),
            new FieldInfo("reward_amount", "DECIMAL", "Referral reward amount")
        ))
    );

    @GetMapping
    public ResponseEntity<List<EventInfo>> listEvents() {
        return ResponseEntity.ok(List.copyOf(EVENTS.values()));
    }

    @GetMapping("/{eventType}")
    public ResponseEntity<EventInfo> getEvent(@PathVariable("eventType") String eventType) {
        EventInfo info = EVENTS.get(eventType);
        if (info == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(info);
    }

    @GetMapping("/{eventType}/fields")
    public ResponseEntity<List<FieldInfo>> getEventFields(@PathVariable("eventType") String eventType) {
        EventInfo info = EVENTS.get(eventType);
        if (info == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(info.fields());
    }

    public record EventInfo(String name, String displayName, List<FieldInfo> fields) {}
    public record FieldInfo(String name, String type, String description) {}
}

