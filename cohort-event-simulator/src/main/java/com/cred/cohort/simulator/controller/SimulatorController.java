package com.cred.cohort.simulator.controller;

import com.cred.cohort.simulator.service.SimulatorService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/simulator")
@RequiredArgsConstructor
public class SimulatorController {

    private final SimulatorService simulatorService;

    @PostMapping("/start")
    public ResponseEntity<Map<String, Object>> start(
            @RequestParam(name = "eventsPerSecond", defaultValue = "10") int eventsPerSecond) {
        simulatorService.setEventsPerSecond(eventsPerSecond);
        simulatorService.start();
        return ResponseEntity.ok(Map.of(
                "status", "started",
                "eventsPerSecond", eventsPerSecond
        ));
    }

    @PostMapping("/stop")
    public ResponseEntity<Map<String, Object>> stop() {
        simulatorService.stop();
        return ResponseEntity.ok(Map.of("status", "stopped"));
    }

    @GetMapping("/status")
    public ResponseEntity<SimulatorService.SimulatorStats> status() {
        return ResponseEntity.ok(simulatorService.getStats());
    }

    @PostMapping("/config")
    public ResponseEntity<Map<String, Object>> configure(
            @RequestParam(name = "eventsPerSecond") int eventsPerSecond) {
        simulatorService.setEventsPerSecond(eventsPerSecond);
        return ResponseEntity.ok(Map.of(
                "eventsPerSecond", eventsPerSecond
        ));
    }

    /**
     * Trigger a burst of high-value payments for a user.
     * This should trigger entry into "power-payers" cohort.
     */
    @PostMapping("/trigger/power-payer/{userId}")
    public ResponseEntity<Map<String, Object>> triggerPowerPayer(@PathVariable("userId") String userId) {
        simulatorService.triggerPowerPayerBurst(userId);
        return ResponseEntity.ok(Map.of(
                "triggered", "power-payer",
                "userId", userId,
                "message", "Sent 4 high-value payments for user"
        ));
    }

    /**
     * Trigger game event burst.
     */
    @PostMapping("/trigger/game-burst/{userId}")
    public ResponseEntity<Map<String, Object>> triggerGameBurst(
            @PathVariable("userId") String userId,
            @RequestParam(name = "gameType", defaultValue = "jackpot_spin") String gameType,
            @RequestParam(name = "count", defaultValue = "5") int count) {
        simulatorService.triggerGameBurst(userId, gameType, count);
        return ResponseEntity.ok(Map.of(
                "triggered", "game-burst",
                "userId", userId,
                "gameType", gameType,
                "count", count
        ));
    }
}

