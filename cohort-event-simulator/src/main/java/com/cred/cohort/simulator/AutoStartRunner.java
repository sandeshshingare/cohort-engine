package com.cred.cohort.simulator;

import com.cred.cohort.simulator.service.SimulatorService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class AutoStartRunner implements ApplicationRunner {

    private final SimulatorService simulatorService;

    @Value("${simulator.auto-start:false}")
    private boolean autoStart;

    @Value("${simulator.events-per-second:10}")
    private int eventsPerSecond;

    @Override
    public void run(ApplicationArguments args) {
        if (autoStart) {
            log.info("Auto-starting simulator with {} events/second", eventsPerSecond);
            simulatorService.setEventsPerSecond(eventsPerSecond);
            simulatorService.start();
        } else {
            log.info("Simulator ready. Use POST /api/simulator/start to begin.");
        }
    }
}

