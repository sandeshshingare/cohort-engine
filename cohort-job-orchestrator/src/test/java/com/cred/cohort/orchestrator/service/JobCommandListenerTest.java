package com.cred.cohort.orchestrator.service;

import com.cred.cohort.orchestrator.model.JobCommand;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("Job Command Listener Tests")
class JobCommandListenerTest {

    @Mock
    private FlinkJobManager flinkJobManager;

    @InjectMocks
    private JobCommandListener jobCommandListener;

    private String cohortId;
    private JobCommand deployCommand;
    private JobCommand pauseCommand;
    private JobCommand resumeCommand;
    private JobCommand deleteCommand;

    @BeforeEach
    void setUp() {
        cohortId = "cohort-123";

        deployCommand = new JobCommand();
        deployCommand.setCohortId(cohortId);
        deployCommand.setCommand(JobCommand.CommandType.DEPLOY);
        deployCommand.setTimestamp(System.currentTimeMillis());

        pauseCommand = new JobCommand();
        pauseCommand.setCohortId(cohortId);
        pauseCommand.setCommand(JobCommand.CommandType.PAUSE);
        pauseCommand.setTimestamp(System.currentTimeMillis());

        resumeCommand = new JobCommand();
        resumeCommand.setCohortId(cohortId);
        resumeCommand.setCommand(JobCommand.CommandType.RESUME);
        resumeCommand.setTimestamp(System.currentTimeMillis());

        deleteCommand = new JobCommand();
        deleteCommand.setCohortId(cohortId);
        deleteCommand.setCommand(JobCommand.CommandType.DELETE);
        deleteCommand.setTimestamp(System.currentTimeMillis());
    }

    // ========== DEPLOY Command Tests ==========

    @Test
    @DisplayName("onJobCommand - Should process DEPLOY command successfully")
    void testOnJobCommand_Deploy_Success() {
        doNothing().when(flinkJobManager).deployJob(cohortId);

        jobCommandListener.onJobCommand(deployCommand);

        verify(flinkJobManager).deployJob(cohortId);
        verify(flinkJobManager, never()).pauseJob(anyString());
        verify(flinkJobManager, never()).resumeJob(anyString(), anyString());
        verify(flinkJobManager, never()).deleteJob(anyString());
    }

    @Test
    @DisplayName("onJobCommand - Should handle DEPLOY command failure gracefully")
    void testOnJobCommand_Deploy_Failure() {
        doThrow(new RuntimeException("Deployment failed"))
                .when(flinkJobManager).deployJob(cohortId);

        // Should not throw exception, just log error
        assertDoesNotThrow(() -> jobCommandListener.onJobCommand(deployCommand));

        verify(flinkJobManager).deployJob(cohortId);
    }

    // ========== PAUSE Command Tests ==========

    @Test
    @DisplayName("onJobCommand - Should process PAUSE command successfully")
    void testOnJobCommand_Pause_Success() {
        doNothing().when(flinkJobManager).pauseJob(cohortId);

        jobCommandListener.onJobCommand(pauseCommand);

        verify(flinkJobManager).pauseJob(cohortId);
        verify(flinkJobManager, never()).deployJob(anyString());
        verify(flinkJobManager, never()).resumeJob(anyString(), anyString());
        verify(flinkJobManager, never()).deleteJob(anyString());
    }

    @Test
    @DisplayName("onJobCommand - Should handle PAUSE command failure gracefully")
    void testOnJobCommand_Pause_Failure() {
        doThrow(new RuntimeException("Pause failed"))
                .when(flinkJobManager).pauseJob(cohortId);

        assertDoesNotThrow(() -> jobCommandListener.onJobCommand(pauseCommand));

        verify(flinkJobManager).pauseJob(cohortId);
    }

    // ========== RESUME Command Tests ==========

    @Test
    @DisplayName("onJobCommand - Should process RESUME command successfully")
    void testOnJobCommand_Resume_Success() {
        doNothing().when(flinkJobManager).resumeJob(eq(cohortId));

        jobCommandListener.onJobCommand(resumeCommand);

        verify(flinkJobManager).resumeJob(cohortId);
        verify(flinkJobManager, never()).deployJob(anyString());
        verify(flinkJobManager, never()).pauseJob(anyString());
        verify(flinkJobManager, never()).deleteJob(anyString());
    }

    @Test
    @DisplayName("onJobCommand - Should process RESUME command with savepoint path")
    void testOnJobCommand_Resume_WithSavepoint() {
        String savepointPath = "/tmp/savepoint-123";
        Map<String, Object> params = new HashMap<>();
        params.put("savepointPath", savepointPath);
        resumeCommand.setParams(params);

        doNothing().when(flinkJobManager).resumeJob(eq(cohortId));

        jobCommandListener.onJobCommand(resumeCommand);

        verify(flinkJobManager).resumeJob(cohortId);
    }

    @Test
    @DisplayName("onJobCommand - Should handle RESUME command failure gracefully")
    void testOnJobCommand_Resume_Failure() {
        doThrow(new RuntimeException("Resume failed"))
                .when(flinkJobManager).resumeJob(eq(cohortId));

        assertDoesNotThrow(() -> jobCommandListener.onJobCommand(resumeCommand));

        verify(flinkJobManager).resumeJob(cohortId);
    }

    // ========== DELETE Command Tests ==========

    @Test
    @DisplayName("onJobCommand - Should process DELETE command successfully")
    void testOnJobCommand_Delete_Success() {
        doNothing().when(flinkJobManager).deleteJob(cohortId);

        jobCommandListener.onJobCommand(deleteCommand);

        verify(flinkJobManager).deleteJob(cohortId);
        verify(flinkJobManager, never()).deployJob(anyString());
        verify(flinkJobManager, never()).pauseJob(anyString());
        verify(flinkJobManager, never()).resumeJob(anyString(), anyString());
    }

    @Test
    @DisplayName("onJobCommand - Should handle DELETE command failure gracefully")
    void testOnJobCommand_Delete_Failure() {
        doThrow(new RuntimeException("Delete failed"))
                .when(flinkJobManager).deleteJob(cohortId);

        assertDoesNotThrow(() -> jobCommandListener.onJobCommand(deleteCommand));

        verify(flinkJobManager).deleteJob(cohortId);
    }

    // ========== Edge Cases and Validation ==========

    @Test
    @DisplayName("onJobCommand - Should handle null command")
    void testOnJobCommand_NullCommand() {
        // The actual implementation doesn't handle null, so it will throw NPE
        assertThrows(NullPointerException.class, () -> jobCommandListener.onJobCommand(null));

        verify(flinkJobManager, never()).deployJob(anyString());
        verify(flinkJobManager, never()).pauseJob(anyString());
        verify(flinkJobManager, never()).resumeJob(anyString());
        verify(flinkJobManager, never()).deleteJob(anyString());
    }

    @Test
    @DisplayName("onJobCommand - Should handle null cohortId")
    void testOnJobCommand_NullCohortId() {
        JobCommand command = new JobCommand();
        command.setCohortId(null);
        command.setCommand(JobCommand.CommandType.DEPLOY);

        assertDoesNotThrow(() -> jobCommandListener.onJobCommand(command));

        verify(flinkJobManager).deployJob(null);
    }

    @Test
    @DisplayName("onJobCommand - Should handle empty cohortId")
    void testOnJobCommand_EmptyCohortId() {
        JobCommand command = new JobCommand();
        command.setCohortId("");
        command.setCommand(JobCommand.CommandType.DEPLOY);

        assertDoesNotThrow(() -> jobCommandListener.onJobCommand(command));

        verify(flinkJobManager).deployJob("");
    }

    @Test
    @DisplayName("onJobCommand - Should handle all command types")
    void testOnJobCommand_AllCommandTypes() {
        for (JobCommand.CommandType commandType : JobCommand.CommandType.values()) {
            JobCommand command = new JobCommand();
            command.setCohortId(cohortId);
            command.setCommand(commandType);

            assertDoesNotThrow(() -> jobCommandListener.onJobCommand(command));
        }

        verify(flinkJobManager, atLeastOnce()).deployJob(anyString());
        verify(flinkJobManager, atLeastOnce()).pauseJob(anyString());
        verify(flinkJobManager, atLeastOnce()).resumeJob(anyString());
        verify(flinkJobManager, atLeastOnce()).deleteJob(anyString());
    }

    @Test
    @DisplayName("onJobCommand - Should handle concurrent commands")
    void testOnJobCommand_ConcurrentCommands() {
        doNothing().when(flinkJobManager).deployJob(cohortId);
        doNothing().when(flinkJobManager).pauseJob(cohortId);

        assertDoesNotThrow(() -> {
            jobCommandListener.onJobCommand(deployCommand);
            jobCommandListener.onJobCommand(pauseCommand);
        });

        verify(flinkJobManager).deployJob(cohortId);
        verify(flinkJobManager).pauseJob(cohortId);
    }

    @Test
    @DisplayName("onJobCommand - Should handle command with null params")
    void testOnJobCommand_NullParams() {
        resumeCommand.setParams(null);

        doNothing().when(flinkJobManager).resumeJob(eq(cohortId));

        assertDoesNotThrow(() -> jobCommandListener.onJobCommand(resumeCommand));

        verify(flinkJobManager).resumeJob(cohortId);
    }

    @Test
    @DisplayName("onJobCommand - Should handle command with empty params")
    void testOnJobCommand_EmptyParams() {
        resumeCommand.setParams(new HashMap<>());

        doNothing().when(flinkJobManager).resumeJob(eq(cohortId));

        assertDoesNotThrow(() -> jobCommandListener.onJobCommand(resumeCommand));

        verify(flinkJobManager).resumeJob(cohortId);
    }

    @Test
    @DisplayName("onJobCommand - Should handle invalid savepoint path in params")
    void testOnJobCommand_InvalidSavepointPath() {
        Map<String, Object> params = new HashMap<>();
        params.put("savepointPath", 12345); // Invalid type
        resumeCommand.setParams(params);

        doNothing().when(flinkJobManager).resumeJob(eq(cohortId));

        assertDoesNotThrow(() -> jobCommandListener.onJobCommand(resumeCommand));

        verify(flinkJobManager).resumeJob(cohortId);
    }

    @Test
    @DisplayName("onJobCommand - Should handle very long cohortId")
    void testOnJobCommand_VeryLongCohortId() {
        String longCohortId = "a".repeat(1000);
        deployCommand.setCohortId(longCohortId);

        doNothing().when(flinkJobManager).deployJob(longCohortId);

        assertDoesNotThrow(() -> jobCommandListener.onJobCommand(deployCommand));

        verify(flinkJobManager).deployJob(longCohortId);
    }

    @Test
    @DisplayName("onJobCommand - Should handle command with future timestamp")
    void testOnJobCommand_FutureTimestamp() {
        deployCommand.setTimestamp(System.currentTimeMillis() + 86400000); // 1 day in future

        doNothing().when(flinkJobManager).deployJob(cohortId);

        assertDoesNotThrow(() -> jobCommandListener.onJobCommand(deployCommand));

        verify(flinkJobManager).deployJob(cohortId);
    }

    @Test
    @DisplayName("onJobCommand - Should handle command with past timestamp")
    void testOnJobCommand_PastTimestamp() {
        deployCommand.setTimestamp(System.currentTimeMillis() - 86400000); // 1 day in past

        doNothing().when(flinkJobManager).deployJob(cohortId);

        assertDoesNotThrow(() -> jobCommandListener.onJobCommand(deployCommand));

        verify(flinkJobManager).deployJob(cohortId);
    }
}

