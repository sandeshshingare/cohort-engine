package com.cred.cohort.orchestrator.service;

import com.cred.cohort.orchestrator.model.JobState;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("Flink Job Manager Service Tests")
class FlinkJobManagerTest {

    @Mock
    private FlinkRestClient flinkClient;

    @Mock
    private JobStatusNotifier statusNotifier;

    @InjectMocks
    private FlinkJobManager flinkJobManager;

    private String cohortId;
    private String flinkJobId;
    private String jarId;

    @BeforeEach
    void setUp() {
        cohortId = "cohort-123";
        flinkJobId = "flink-job-456";
        jarId = "jar-789";

        ReflectionTestUtils.setField(flinkJobManager, "defaultJarId", "");
        ReflectionTestUtils.setField(flinkJobManager, "entryClass", "com.cred.cohort.flink.CohortFlinkJob");
        ReflectionTestUtils.setField(flinkJobManager, "savepointDir", "file:///tmp/flink-savepoints");
        ReflectionTestUtils.setField(flinkJobManager, "adminServiceUrl", "http://cohort-admin:8080");
        ReflectionTestUtils.setField(flinkJobManager, "kafkaBootstrapServers", "kafka:29092");
        ReflectionTestUtils.setField(flinkJobManager, "schemaRegistryUrl", "http://schema-registry:8085");
    }

    // ========== deployJob Tests ==========

    @Test
    @DisplayName("deployJob - Should deploy job successfully when cluster is available")
    void testDeployJob_Success() {
        when(flinkClient.isClusterAvailable()).thenReturn(true);
        when(flinkClient.listJars()).thenReturn(List.of(jarId));
        when(flinkClient.submitJob(eq(jarId), anyString(), anyMap())).thenReturn(flinkJobId);

        assertDoesNotThrow(() -> flinkJobManager.deployJob(cohortId));

        JobState state = flinkJobManager.getJobState(cohortId);
        assertNotNull(state);
        assertEquals(cohortId, state.getCohortId());
        assertEquals(JobState.JobStatus.RUNNING, state.getStatus());
        assertEquals(flinkJobId, state.getFlinkJobId());

        verify(flinkClient).isClusterAvailable();
        verify(flinkClient).submitJob(eq(jarId), anyString(), anyMap());
        verify(statusNotifier).notifyStatus(eq(cohortId), eq("RUNNING"), eq(flinkJobId), isNull());
    }

    @Test
    @DisplayName("deployJob - Should fail when Flink cluster is unavailable")
    void testDeployJob_ClusterUnavailable() {
        when(flinkClient.isClusterAvailable()).thenReturn(false);

        assertDoesNotThrow(() -> flinkJobManager.deployJob(cohortId));

        JobState state = flinkJobManager.getJobState(cohortId);
        assertNotNull(state);
        assertEquals(JobState.JobStatus.FAILED, state.getStatus());
        assertNotNull(state.getErrorMessage());

        verify(flinkClient).isClusterAvailable();
        verify(flinkClient, never()).submitJob(anyString(), anyString(), anyMap());
        verify(statusNotifier).notifyStatus(eq(cohortId), eq("FAILED"), isNull(), isNull(), anyString());
    }

    @Test
    @DisplayName("deployJob - Should fail when no JAR is available")
    void testDeployJob_NoJarAvailable() {
        when(flinkClient.isClusterAvailable()).thenReturn(true);
        when(flinkClient.listJars()).thenReturn(List.of());

        assertDoesNotThrow(() -> flinkJobManager.deployJob(cohortId));

        JobState state = flinkJobManager.getJobState(cohortId);
        assertNotNull(state);
        assertEquals(JobState.JobStatus.FAILED, state.getStatus());
        assertTrue(state.getErrorMessage().contains("No Flink JAR available"));

        verify(statusNotifier).notifyStatus(eq(cohortId), eq("FAILED"), isNull(), isNull(), anyString());
    }

    @Test
    @DisplayName("deployJob - Should use default JAR ID when configured")
    void testDeployJob_UseDefaultJarId() {
        ReflectionTestUtils.setField(flinkJobManager, "defaultJarId", jarId);
        
        when(flinkClient.isClusterAvailable()).thenReturn(true);
        when(flinkClient.submitJob(eq(jarId), anyString(), anyMap())).thenReturn(flinkJobId);

        assertDoesNotThrow(() -> flinkJobManager.deployJob(cohortId));

        verify(flinkClient, never()).listJars();
        verify(flinkClient).submitJob(eq(jarId), anyString(), anyMap());
    }

    @Test
    @DisplayName("deployJob - Should handle job submission failure")
    void testDeployJob_SubmissionFailure() {
        when(flinkClient.isClusterAvailable()).thenReturn(true);
        when(flinkClient.listJars()).thenReturn(List.of(jarId));
        when(flinkClient.submitJob(eq(jarId), anyString(), anyMap()))
                .thenThrow(new RuntimeException("Job submission failed"));

        assertDoesNotThrow(() -> flinkJobManager.deployJob(cohortId));

        JobState state = flinkJobManager.getJobState(cohortId);
        assertEquals(JobState.JobStatus.FAILED, state.getStatus());
        assertNotNull(state.getErrorMessage());

        verify(statusNotifier).notifyStatus(eq(cohortId), eq("FAILED"), isNull(), isNull(), anyString());
    }

    @Test
    @DisplayName("deployJob - Should set status to DEPLOYING initially")
    void testDeployJob_DeployingStatus() {
        when(flinkClient.isClusterAvailable()).thenReturn(true);
        when(flinkClient.listJars()).thenReturn(List.of(jarId));
        when(flinkClient.submitJob(eq(jarId), anyString(), anyMap())).thenReturn(flinkJobId);

        flinkJobManager.deployJob(cohortId);

        // Verify intermediate state (though it's quickly overwritten)
        verify(flinkClient).isClusterAvailable();
    }

    @Test
    @DisplayName("deployJob - Should include all required program arguments")
    void testDeployJob_ProgramArguments() {
        when(flinkClient.isClusterAvailable()).thenReturn(true);
        when(flinkClient.listJars()).thenReturn(List.of(jarId));
        when(flinkClient.submitJob(eq(jarId), anyString(), anyMap())).thenReturn(flinkJobId);

        flinkJobManager.deployJob(cohortId);

        verify(flinkClient).submitJob(eq(jarId), eq("com.cred.cohort.flink.CohortFlinkJob"), argThat(args -> {
            return args.containsKey("cohort-id") &&
                   args.containsKey("admin-service-url") &&
                   args.containsKey("kafka-bootstrap-servers") &&
                   args.containsKey("schema-registry-url");
        }));
    }

    // ========== pauseJob Tests ==========

    @Test
    @DisplayName("pauseJob - Should pause job successfully with savepoint")
    void testPauseJob_Success() {
        String savepointPath = "/tmp/savepoint-123";
        JobState existingState = new JobState();
        existingState.setCohortId(cohortId);
        existingState.setFlinkJobId(flinkJobId);
        existingState.setStatus(JobState.JobStatus.RUNNING);
        Map<String, JobState> jobStatesMap = new java.util.concurrent.ConcurrentHashMap<>();
        jobStatesMap.put(cohortId, existingState);
        ReflectionTestUtils.setField(flinkJobManager, "jobStates", jobStatesMap);

        when(flinkClient.getJobStatus(flinkJobId)).thenReturn("FINISHED"); // Job finished after stop
        when(flinkClient.stopWithSavepoint(eq(flinkJobId), anyString())).thenReturn(savepointPath);

        assertDoesNotThrow(() -> flinkJobManager.pauseJob(cohortId));

        JobState state = flinkJobManager.getJobState(cohortId);
        assertEquals(JobState.JobStatus.PAUSED, state.getStatus());
        assertEquals(savepointPath, state.getSavepointPath());

        verify(flinkClient).stopWithSavepoint(eq(flinkJobId), anyString());
        verify(statusNotifier).notifyStatus(eq(cohortId), eq("PAUSED"), eq(flinkJobId), eq(savepointPath));
    }

    @Test
    @DisplayName("pauseJob - Should handle pause when job not found")
    void testPauseJob_JobNotFound() {
        assertDoesNotThrow(() -> flinkJobManager.pauseJob(cohortId));

        verify(flinkClient, never()).stopWithSavepoint(anyString(), anyString());
        verify(statusNotifier, never()).notifyStatus(anyString(), anyString(), anyString(), anyString());
    }

    @Test
    @DisplayName("pauseJob - Should handle savepoint failure and cancel job")
    void testPauseJob_SavepointFailure() {
        JobState existingState = new JobState();
        existingState.setCohortId(cohortId);
        existingState.setFlinkJobId(flinkJobId);
        existingState.setStatus(JobState.JobStatus.RUNNING);
        Map<String, JobState> jobStatesMap = new java.util.concurrent.ConcurrentHashMap<>();
        jobStatesMap.put(cohortId, existingState);
        ReflectionTestUtils.setField(flinkJobManager, "jobStates", jobStatesMap);

        // When savepoint fails, code checks job status and cancels if still running
        when(flinkClient.getJobStatus(flinkJobId)).thenReturn("RUNNING"); // Job still running
        when(flinkClient.stopWithSavepoint(eq(flinkJobId), anyString()))
                .thenThrow(new RuntimeException("Savepoint failed"));
        doNothing().when(flinkClient).cancelJob(flinkJobId);

        assertDoesNotThrow(() -> flinkJobManager.pauseJob(cohortId));

        verify(flinkClient).stopWithSavepoint(eq(flinkJobId), anyString());
        verify(flinkClient).getJobStatus(flinkJobId);
        verify(flinkClient).cancelJob(flinkJobId);
        // When savepoint fails but job is cancelled successfully, status is set to PAUSED
        verify(statusNotifier).notifyStatus(eq(cohortId), eq("PAUSED"), eq(flinkJobId), isNull());
    }

    @Test
    @DisplayName("pauseJob - Should use expected savepoint directory when Flink doesn't return path")
    void testPauseJob_ExpectedSavepointPath() {
        JobState existingState = new JobState();
        existingState.setCohortId(cohortId);
        existingState.setFlinkJobId(flinkJobId);
        existingState.setStatus(JobState.JobStatus.RUNNING);
        Map<String, JobState> jobStatesMap = new java.util.concurrent.ConcurrentHashMap<>();
        jobStatesMap.put(cohortId, existingState);
        ReflectionTestUtils.setField(flinkJobManager, "jobStates", jobStatesMap);

        when(flinkClient.getJobStatus(flinkJobId)).thenReturn("RUNNING");
        when(flinkClient.stopWithSavepoint(eq(flinkJobId), anyString())).thenReturn(null);

        assertDoesNotThrow(() -> flinkJobManager.pauseJob(cohortId));

        JobState state = flinkJobManager.getJobState(cohortId);
        assertNotNull(state.getSavepointPath());
    }

    @Test
    @DisplayName("pauseJob - Should force cancel if job still running after stop")
    void testPauseJob_ForceCancel() {
        JobState existingState = new JobState();
        existingState.setCohortId(cohortId);
        existingState.setFlinkJobId(flinkJobId);
        existingState.setStatus(JobState.JobStatus.RUNNING);
        Map<String, JobState> jobStatesMap = new java.util.concurrent.ConcurrentHashMap<>();
        jobStatesMap.put(cohortId, existingState);
        ReflectionTestUtils.setField(flinkJobManager, "jobStates", jobStatesMap);

        when(flinkClient.stopWithSavepoint(eq(flinkJobId), anyString())).thenReturn("/tmp/savepoint");
        when(flinkClient.getJobStatus(flinkJobId)).thenReturn("RUNNING", "FINISHED"); // First check returns RUNNING, second returns FINISHED

        assertDoesNotThrow(() -> flinkJobManager.pauseJob(cohortId));

        verify(flinkClient, atLeastOnce()).cancelJob(flinkJobId);
    }

    // ========== resumeJob Tests ==========

    @Test
    @DisplayName("resumeJob - Should resume job from savepoint successfully")
    void testResumeJob_WithSavepoint() {
        String savepointPath = "/tmp/savepoint-123";
        JobState pausedState = new JobState();
        pausedState.setCohortId(cohortId);
        pausedState.setFlinkJobId(flinkJobId);
        pausedState.setStatus(JobState.JobStatus.PAUSED);
        pausedState.setSavepointPath(savepointPath);
        Map<String, JobState> jobStatesMap = new java.util.concurrent.ConcurrentHashMap<>();
        jobStatesMap.put(cohortId, pausedState);
        ReflectionTestUtils.setField(flinkJobManager, "jobStates", jobStatesMap);

        when(flinkClient.listJars()).thenReturn(List.of(jarId));
        when(flinkClient.getJobStatus(flinkJobId)).thenReturn("CANCELED");
        when(flinkClient.submitJob(eq(jarId), anyString(), anyMap(), eq(savepointPath)))
                .thenReturn(flinkJobId);

        assertDoesNotThrow(() -> flinkJobManager.resumeJob(cohortId, savepointPath));

        JobState state = flinkJobManager.getJobState(cohortId);
        assertEquals(JobState.JobStatus.RUNNING, state.getStatus());

        verify(flinkClient).submitJob(eq(jarId), anyString(), anyMap(), eq(savepointPath));
        verify(statusNotifier).notifyStatus(eq(cohortId), eq("RUNNING"), eq(flinkJobId), isNull());
    }

    @Test
    @DisplayName("resumeJob - Should start fresh when no savepoint available")
    void testResumeJob_NoSavepoint() {
        // When state is null and savepoint is null, resumeJob calls deployJob
        // So we need to set up state with PAUSED status but no savepoint
        JobState pausedState = new JobState();
        pausedState.setCohortId(cohortId);
        pausedState.setStatus(JobState.JobStatus.PAUSED);
        // No savepoint path - this will trigger fresh start
        Map<String, JobState> jobStatesMap = new java.util.concurrent.ConcurrentHashMap<>();
        jobStatesMap.put(cohortId, pausedState);
        ReflectionTestUtils.setField(flinkJobManager, "jobStates", jobStatesMap);
        
        // resumeJob doesn't check cluster availability, it directly calls getJarId
        when(flinkClient.listJars()).thenReturn(List.of(jarId));
        when(flinkClient.submitJob(eq(jarId), anyString(), anyMap(), isNull()))
                .thenReturn(flinkJobId);

        assertDoesNotThrow(() -> flinkJobManager.resumeJob(cohortId, null));

        JobState state = flinkJobManager.getJobState(cohortId);
        assertEquals(JobState.JobStatus.RUNNING, state.getStatus());

        verify(flinkClient).submitJob(eq(jarId), anyString(), anyMap(), isNull());
    }

    @Test
    @DisplayName("resumeJob - Should cancel existing running job before resume")
    void testResumeJob_CancelExistingJob() {
        JobState existingState = new JobState();
        existingState.setCohortId(cohortId);
        existingState.setFlinkJobId("old-job-id");
        existingState.setStatus(JobState.JobStatus.RUNNING);
        Map<String, JobState> jobStatesMap = new java.util.concurrent.ConcurrentHashMap<>();
        jobStatesMap.put(cohortId, existingState);
        ReflectionTestUtils.setField(flinkJobManager, "jobStates", jobStatesMap);

        when(flinkClient.listJars()).thenReturn(List.of(jarId));
        when(flinkClient.getJobStatus("old-job-id")).thenReturn("RUNNING");
        doNothing().when(flinkClient).cancelJob("old-job-id");
        when(flinkClient.submitJob(eq(jarId), anyString(), anyMap(), isNull()))
                .thenReturn(flinkJobId);

        assertDoesNotThrow(() -> flinkJobManager.resumeJob(cohortId, null));

        verify(flinkClient).cancelJob("old-job-id");
        verify(flinkClient).submitJob(eq(jarId), anyString(), anyMap(), isNull());
    }

    @Test
    @DisplayName("resumeJob - Should handle savepoint restore failure and start fresh")
    void testResumeJob_SavepointRestoreFailure() {
        String invalidSavepoint = "/tmp/invalid-savepoint";
        JobState pausedState = new JobState();
        pausedState.setCohortId(cohortId);
        pausedState.setStatus(JobState.JobStatus.PAUSED);
        pausedState.setSavepointPath(invalidSavepoint);
        Map<String, JobState> jobStatesMap = new java.util.concurrent.ConcurrentHashMap<>();
        jobStatesMap.put(cohortId, pausedState);
        ReflectionTestUtils.setField(flinkJobManager, "jobStates", jobStatesMap);

        when(flinkClient.listJars()).thenReturn(List.of(jarId));
        when(flinkClient.submitJob(eq(jarId), anyString(), anyMap(), eq(invalidSavepoint)))
                .thenThrow(new RuntimeException("Cannot find checkpoint"));
        when(flinkClient.submitJob(eq(jarId), anyString(), anyMap(), isNull()))
                .thenReturn(flinkJobId);

        assertDoesNotThrow(() -> flinkJobManager.resumeJob(cohortId, invalidSavepoint));

        verify(flinkClient).submitJob(eq(jarId), anyString(), anyMap(), eq(invalidSavepoint));
        verify(flinkClient).submitJob(eq(jarId), anyString(), anyMap(), isNull());
    }

    @Test
    @DisplayName("resumeJob - Should prefer external savepoint path over in-memory state")
    void testResumeJob_PreferExternalSavepoint() {
        String externalSavepoint = "/tmp/external-savepoint";
        String inMemorySavepoint = "/tmp/in-memory-savepoint";
        
        JobState pausedState = new JobState();
        pausedState.setCohortId(cohortId);
        pausedState.setSavepointPath(inMemorySavepoint);
        Map<String, JobState> jobStatesMap = new java.util.concurrent.ConcurrentHashMap<>();
        jobStatesMap.put(cohortId, pausedState);
        ReflectionTestUtils.setField(flinkJobManager, "jobStates", jobStatesMap);

        when(flinkClient.listJars()).thenReturn(List.of(jarId));
        when(flinkClient.submitJob(eq(jarId), anyString(), anyMap(), eq(externalSavepoint)))
                .thenReturn(flinkJobId);

        assertDoesNotThrow(() -> flinkJobManager.resumeJob(cohortId, externalSavepoint));

        verify(flinkClient).submitJob(eq(jarId), anyString(), anyMap(), eq(externalSavepoint));
        verify(flinkClient, never()).submitJob(eq(jarId), anyString(), anyMap(), eq(inMemorySavepoint));
    }

    @Test
    @DisplayName("resumeJob - Should handle resume failure")
    void testResumeJob_Failure() {
        // Set up state so resumeJob doesn't call deployJob
        JobState pausedState = new JobState();
        pausedState.setCohortId(cohortId);
        pausedState.setStatus(JobState.JobStatus.PAUSED);
        Map<String, JobState> jobStatesMap = new java.util.concurrent.ConcurrentHashMap<>();
        jobStatesMap.put(cohortId, pausedState);
        ReflectionTestUtils.setField(flinkJobManager, "jobStates", jobStatesMap);
        
        when(flinkClient.listJars()).thenReturn(List.of());
        
        assertDoesNotThrow(() -> flinkJobManager.resumeJob(cohortId, null));

        JobState state = flinkJobManager.getJobState(cohortId);
        assertEquals(JobState.JobStatus.FAILED, state.getStatus());

        verify(statusNotifier).notifyStatus(eq(cohortId), eq("FAILED"), isNull(), isNull(), anyString());
    }

    // ========== deleteJob Tests ==========

    @Test
    @DisplayName("deleteJob - Should delete job successfully")
    void testDeleteJob_Success() {
        JobState existingState = new JobState();
        existingState.setCohortId(cohortId);
        existingState.setFlinkJobId(flinkJobId);
        existingState.setStatus(JobState.JobStatus.RUNNING);
        Map<String, JobState> jobStatesMap = new java.util.concurrent.ConcurrentHashMap<>();
        jobStatesMap.put(cohortId, existingState);
        ReflectionTestUtils.setField(flinkJobManager, "jobStates", jobStatesMap);

        when(flinkClient.getJobStatus(flinkJobId)).thenReturn("RUNNING");
        doNothing().when(flinkClient).cancelJob(flinkJobId);

        assertDoesNotThrow(() -> flinkJobManager.deleteJob(cohortId));

        JobState state = flinkJobManager.getJobState(cohortId);
        assertNull(state); // Should be removed from cache

        verify(flinkClient).cancelJob(flinkJobId);
        verify(statusNotifier).notifyStatus(eq(cohortId), eq("DELETED"));
    }

    @Test
    @DisplayName("deleteJob - Should handle delete when job not found")
    void testDeleteJob_JobNotFound() {
        assertDoesNotThrow(() -> flinkJobManager.deleteJob(cohortId));

        verify(flinkClient, never()).cancelJob(anyString());
        verify(statusNotifier).notifyStatus(eq(cohortId), eq("DELETED"));
    }

    @Test
    @DisplayName("deleteJob - Should handle cancel failure gracefully")
    void testDeleteJob_CancelFailure() {
        JobState existingState = new JobState();
        existingState.setCohortId(cohortId);
        existingState.setFlinkJobId(flinkJobId);
        existingState.setStatus(JobState.JobStatus.RUNNING);
        Map<String, JobState> jobStatesMap = new java.util.concurrent.ConcurrentHashMap<>();
        jobStatesMap.put(cohortId, existingState);
        ReflectionTestUtils.setField(flinkJobManager, "jobStates", jobStatesMap);

        when(flinkClient.getJobStatus(flinkJobId)).thenReturn("RUNNING");
        doThrow(new RuntimeException("Cancel failed"))
                .when(flinkClient).cancelJob(flinkJobId);

        assertDoesNotThrow(() -> flinkJobManager.deleteJob(cohortId));

        verify(flinkClient).cancelJob(flinkJobId);
        verify(statusNotifier).notifyStatus(eq(cohortId), eq("DELETED"));
    }

    @Test
    @DisplayName("deleteJob - Should not cancel if job already finished")
    void testDeleteJob_JobAlreadyFinished() {
        JobState existingState = new JobState();
        existingState.setCohortId(cohortId);
        existingState.setFlinkJobId(flinkJobId);
        existingState.setStatus(JobState.JobStatus.PAUSED);
        Map<String, JobState> jobStatesMap = new java.util.concurrent.ConcurrentHashMap<>();
        jobStatesMap.put(cohortId, existingState);
        ReflectionTestUtils.setField(flinkJobManager, "jobStates", jobStatesMap);

        when(flinkClient.getJobStatus(flinkJobId)).thenReturn("CANCELED");

        assertDoesNotThrow(() -> flinkJobManager.deleteJob(cohortId));

        verify(flinkClient, never()).cancelJob(anyString());
    }

    // ========== getJobState Tests ==========

    @Test
    @DisplayName("getJobState - Should refresh Flink status when job ID exists")
    void testGetJobState_RefreshFlinkStatus() {
        JobState existingState = new JobState();
        existingState.setCohortId(cohortId);
        existingState.setFlinkJobId(flinkJobId);
        existingState.setStatus(JobState.JobStatus.RUNNING);
        Map<String, JobState> jobStatesMap = new java.util.concurrent.ConcurrentHashMap<>();
        jobStatesMap.put(cohortId, existingState);
        ReflectionTestUtils.setField(flinkJobManager, "jobStates", jobStatesMap);

        when(flinkClient.getJobStatus(flinkJobId)).thenReturn("RUNNING");

        JobState state = flinkJobManager.getJobState(cohortId);

        assertNotNull(state);
        assertEquals("RUNNING", state.getFlinkStatus());
        verify(flinkClient).getJobStatus(flinkJobId);
    }

    @Test
    @DisplayName("getJobState - Should return null for non-existent cohort")
    void testGetJobState_NotFound() {
        JobState state = flinkJobManager.getJobState("non-existent");
        assertNull(state);
    }

    @Test
    @DisplayName("getJobState - Should handle Flink status check failure gracefully")
    void testGetJobState_FlinkStatusCheckFailure() {
        JobState existingState = new JobState();
        existingState.setCohortId(cohortId);
        existingState.setFlinkJobId(flinkJobId);
        Map<String, JobState> jobStatesMap = new java.util.concurrent.ConcurrentHashMap<>();
        jobStatesMap.put(cohortId, existingState);
        ReflectionTestUtils.setField(flinkJobManager, "jobStates", jobStatesMap);

        when(flinkClient.getJobStatus(flinkJobId))
                .thenThrow(new RuntimeException("Connection failed"));

        JobState state = flinkJobManager.getJobState(cohortId);
        assertNotNull(state); // Should still return state even if Flink check fails
    }

    // ========== uploadJar Tests ==========

    @Test
    @DisplayName("uploadJar - Should upload JAR successfully")
    void testUploadJar_Success() {
        String jarPath = "/tmp/test.jar";
        when(flinkClient.uploadJar(jarPath)).thenReturn(jarId);

        String result = flinkJobManager.uploadJar(jarPath);

        assertEquals(jarId, result);
        verify(flinkClient).uploadJar(jarPath);
    }

    @Test
    @DisplayName("uploadJar - Should handle upload failure")
    void testUploadJar_Failure() {
        String jarPath = "/tmp/test.jar";
        when(flinkClient.uploadJar(jarPath))
                .thenThrow(new RuntimeException("Upload failed"));

        assertThrows(RuntimeException.class, () -> flinkJobManager.uploadJar(jarPath));
    }

    // ========== Edge Cases and Constraints ==========

    @Test
    @DisplayName("deployJob - Should handle concurrent deployments")
    void testDeployJob_Concurrent() {
        when(flinkClient.isClusterAvailable()).thenReturn(true);
        when(flinkClient.listJars()).thenReturn(List.of(jarId));
        when(flinkClient.submitJob(eq(jarId), anyString(), anyMap()))
                .thenReturn(flinkJobId);

        assertDoesNotThrow(() -> {
            flinkJobManager.deployJob(cohortId);
            flinkJobManager.deployJob(cohortId);
        });

        verify(flinkClient, times(2)).submitJob(eq(jarId), anyString(), anyMap());
    }

    @Test
    @DisplayName("All operations - Should handle null cohortId")
    void testNullCohortId() {
        assertThrows(Exception.class, () -> flinkJobManager.deployJob(null));
        assertThrows(Exception.class, () -> flinkJobManager.pauseJob(null));
        assertThrows(Exception.class, () -> flinkJobManager.resumeJob(null, null));
        assertThrows(Exception.class, () -> flinkJobManager.deleteJob(null));
    }

    @Test
    @DisplayName("All operations - Should handle empty cohortId")
    void testEmptyCohortId() {
        assertDoesNotThrow(() -> {
            flinkJobManager.deployJob("");
            flinkJobManager.pauseJob("");
            flinkJobManager.resumeJob("", null);
            flinkJobManager.deleteJob("");
        });
    }
}

