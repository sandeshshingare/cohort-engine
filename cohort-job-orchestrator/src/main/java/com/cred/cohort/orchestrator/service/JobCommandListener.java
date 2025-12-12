package com.cred.cohort.orchestrator.service;

import com.cred.cohort.orchestrator.model.JobCommand;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class JobCommandListener {

    private final FlinkJobManager flinkJobManager;

    @KafkaListener(
        topics = "${cohort.kafka.topics.job-commands}",
        groupId = "${spring.kafka.consumer.group-id}"
    )
    public void onJobCommand(JobCommand command) {
        log.info("Received job command: {} for cohort: {}", command.getCommand(), command.getCohortId());

        try {
            switch (command.getCommand()) {
                case DEPLOY -> flinkJobManager.deployJob(command.getCohortId());
                case PAUSE -> flinkJobManager.pauseJob(command.getCohortId());
                case RESUME -> flinkJobManager.resumeJob(command.getCohortId());
                case DELETE -> flinkJobManager.deleteJob(command.getCohortId());
            }
        } catch (Exception e) {
            log.error("Failed to process command: {} for cohort: {}", 
                command.getCommand(), command.getCohortId(), e);
        }
    }
}

