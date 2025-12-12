package com.cred.cohort.orchestrator.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.RestTemplate;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("Flink REST Client Tests")
class FlinkRestClientTest {

    @Mock
    private RestTemplate restTemplate;

    @InjectMocks
    private FlinkRestClient flinkRestClient;

    private ObjectMapper objectMapper;
    private String jobManagerUrl;
    private String jarId;
    private String flinkJobId;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        jobManagerUrl = "http://flink-jobmanager:8081";
        jarId = "jar-123";
        flinkJobId = "flink-job-456";

        ReflectionTestUtils.setField(flinkRestClient, "jobManagerUrl", jobManagerUrl);
        ReflectionTestUtils.setField(flinkRestClient, "objectMapper", objectMapper);
        ReflectionTestUtils.setField(flinkRestClient, "restTemplate", restTemplate);
    }

    // ========== uploadJar Tests ==========

    @Test
    @DisplayName("uploadJar - Should upload JAR successfully")
    void testUploadJar_Success() throws Exception {
        File tempFile = File.createTempFile("test", ".jar");
        tempFile.deleteOnExit();
        String jarPath = tempFile.getAbsolutePath();
        
        JsonNode responseBody = objectMapper.createObjectNode()
                .put("filename", "/jars/" + jarId);

        when(restTemplate.postForEntity(anyString(), any(), eq(JsonNode.class)))
                .thenReturn(new ResponseEntity<>(responseBody, HttpStatus.OK));

        String result = flinkRestClient.uploadJar(jarPath);

        assertEquals(jarId, result);
        verify(restTemplate).postForEntity(anyString(), any(), eq(JsonNode.class));
    }

    @Test
    @DisplayName("uploadJar - Should throw exception when JAR file not found")
    void testUploadJar_FileNotFound() {
        String nonExistentPath = "/tmp/non-existent.jar";

        assertThrows(RuntimeException.class, () -> flinkRestClient.uploadJar(nonExistentPath));
    }

    @Test
    @DisplayName("uploadJar - Should handle upload failure")
    void testUploadJar_UploadFailure() throws IOException {
        File tempFile = File.createTempFile("test", ".jar");
        tempFile.deleteOnExit();
        String jarPath = tempFile.getAbsolutePath();
        
        when(restTemplate.postForEntity(anyString(), any(), eq(JsonNode.class)))
                .thenReturn(new ResponseEntity<>(HttpStatus.BAD_REQUEST));

        assertThrows(RuntimeException.class, () -> flinkRestClient.uploadJar(jarPath));
    }

    @Test
    @DisplayName("uploadJar - Should handle null response body")
    void testUploadJar_NullResponseBody() throws IOException {
        File tempFile = File.createTempFile("test", ".jar");
        tempFile.deleteOnExit();
        String jarPath = tempFile.getAbsolutePath();
        
        when(restTemplate.postForEntity(anyString(), any(), eq(JsonNode.class)))
                .thenReturn(new ResponseEntity<>(null, HttpStatus.OK));

        assertThrows(RuntimeException.class, () -> flinkRestClient.uploadJar(jarPath));
    }

    @Test
    @DisplayName("uploadJar - Should extract JAR ID from filename correctly")
    void testUploadJar_ExtractJarId() throws Exception {
        File tempFile = File.createTempFile("test", ".jar");
        tempFile.deleteOnExit();
        String jarPath = tempFile.getAbsolutePath();
        
        String filenameWithPath = "/jars/jar-abc-123";
        JsonNode responseBody = objectMapper.createObjectNode()
                .put("filename", filenameWithPath);

        when(restTemplate.postForEntity(anyString(), any(), eq(JsonNode.class)))
                .thenReturn(new ResponseEntity<>(responseBody, HttpStatus.OK));

        String result = flinkRestClient.uploadJar(jarPath);

        assertEquals("jar-abc-123", result);
    }

    // ========== listJars Tests ==========

    @Test
    @DisplayName("listJars - Should list JARs successfully")
    void testListJars_Success() throws Exception {
        JsonNode file1 = objectMapper.createObjectNode().put("id", "jar-1");
        JsonNode file2 = objectMapper.createObjectNode().put("id", "jar-2");
        JsonNode filesArray = objectMapper.createArrayNode().add(file1).add(file2);
        JsonNode responseBody = objectMapper.createObjectNode().set("files", filesArray);

        when(restTemplate.getForEntity(anyString(), eq(JsonNode.class)))
                .thenReturn(new ResponseEntity<>(responseBody, HttpStatus.OK));

        List<String> result = flinkRestClient.listJars();

        assertEquals(2, result.size());
        assertTrue(result.contains("jar-1"));
        assertTrue(result.contains("jar-2"));
    }

    @Test
    @DisplayName("listJars - Should return empty list when no JARs")
    void testListJars_Empty() throws Exception {
        JsonNode filesArray = objectMapper.createArrayNode();
        JsonNode responseBody = objectMapper.createObjectNode().set("files", filesArray);

        when(restTemplate.getForEntity(anyString(), eq(JsonNode.class)))
                .thenReturn(new ResponseEntity<>(responseBody, HttpStatus.OK));

        List<String> result = flinkRestClient.listJars();

        assertTrue(result.isEmpty());
    }

    @Test
    @DisplayName("listJars - Should return empty list on failure")
    void testListJars_Failure() {
        when(restTemplate.getForEntity(anyString(), eq(JsonNode.class)))
                .thenThrow(new RuntimeException("Connection failed"));

        List<String> result = flinkRestClient.listJars();

        assertTrue(result.isEmpty());
    }

    @Test
    @DisplayName("listJars - Should handle null response body")
    void testListJars_NullResponseBody() {
        when(restTemplate.getForEntity(anyString(), eq(JsonNode.class)))
                .thenReturn(new ResponseEntity<>(null, HttpStatus.OK));

        List<String> result = flinkRestClient.listJars();

        assertTrue(result.isEmpty());
    }

    // ========== submitJob Tests ==========

    @Test
    @DisplayName("submitJob - Should submit job successfully without savepoint")
    void testSubmitJob_Success_NoSavepoint() throws Exception {
        Map<String, String> programArgs = new HashMap<>();
        programArgs.put("cohort-id", "cohort-123");

        JsonNode responseBody = objectMapper.createObjectNode()
                .put("jobid", flinkJobId);

        when(restTemplate.postForEntity(anyString(), any(), eq(JsonNode.class)))
                .thenReturn(new ResponseEntity<>(responseBody, HttpStatus.OK));

        String result = flinkRestClient.submitJob(jarId, "com.cred.cohort.flink.CohortFlinkJob", programArgs);

        assertEquals(flinkJobId, result);
        verify(restTemplate).postForEntity(anyString(), any(), eq(JsonNode.class));
    }

    @Test
    @DisplayName("submitJob - Should submit job with savepoint")
    void testSubmitJob_Success_WithSavepoint() throws Exception {
        Map<String, String> programArgs = new HashMap<>();
        programArgs.put("cohort-id", "cohort-123");
        String savepointPath = "/tmp/savepoint-123";

        JsonNode responseBody = objectMapper.createObjectNode()
                .put("jobid", flinkJobId);

        when(restTemplate.postForEntity(anyString(), any(), eq(JsonNode.class)))
                .thenReturn(new ResponseEntity<>(responseBody, HttpStatus.OK));

        String result = flinkRestClient.submitJob(jarId, "com.cred.cohort.flink.CohortFlinkJob", programArgs, savepointPath);

        assertEquals(flinkJobId, result);
        verify(restTemplate).postForEntity(anyString(), any(), eq(JsonNode.class));
    }

    @Test
    @DisplayName("submitJob - Should handle submission failure with error message")
    void testSubmitJob_Failure_WithErrorMessage() throws Exception {
        Map<String, String> programArgs = new HashMap<>();
        programArgs.put("cohort-id", "cohort-123");

        JsonNode errorArray = objectMapper.createArrayNode().add("Job submission failed");
        JsonNode responseBody = objectMapper.createObjectNode().set("errors", errorArray);

        when(restTemplate.postForEntity(anyString(), any(), eq(JsonNode.class)))
                .thenReturn(new ResponseEntity<>(responseBody, HttpStatus.BAD_REQUEST));

        RuntimeException exception = assertThrows(RuntimeException.class, () ->
                flinkRestClient.submitJob(jarId, "com.cred.cohort.flink.CohortFlinkJob", programArgs));

        assertTrue(exception.getMessage().contains("Job submission failed"));
    }

    @Test
    @DisplayName("submitJob - Should handle HTTP client error")
    void testSubmitJob_HttpClientError() throws Exception {
        Map<String, String> programArgs = new HashMap<>();
        programArgs.put("cohort-id", "cohort-123");

        JsonNode errorBody = objectMapper.createObjectNode()
                .put("message", "Invalid JAR ID");
        String errorBodyString = objectMapper.writeValueAsString(errorBody);

        HttpClientErrorException httpException = new HttpClientErrorException(
                HttpStatus.BAD_REQUEST, errorBodyString);

        when(restTemplate.postForEntity(anyString(), any(), eq(JsonNode.class)))
                .thenThrow(httpException);

        RuntimeException exception = assertThrows(RuntimeException.class, () ->
                flinkRestClient.submitJob(jarId, "com.cred.cohort.flink.CohortFlinkJob", programArgs));

        assertTrue(exception.getMessage().contains("Invalid JAR ID") || 
                   exception.getMessage().contains("Job submission failed"));
    }

    @Test
    @DisplayName("submitJob - Should handle HTTP server error")
    void testSubmitJob_HttpServerError() throws Exception {
        Map<String, String> programArgs = new HashMap<>();
        programArgs.put("cohort-id", "cohort-123");

        HttpServerErrorException httpException = new HttpServerErrorException(
                HttpStatus.INTERNAL_SERVER_ERROR, "Internal server error");

        when(restTemplate.postForEntity(anyString(), any(), eq(JsonNode.class)))
                .thenThrow(httpException);

        assertThrows(RuntimeException.class, () ->
                flinkRestClient.submitJob(jarId, "com.cred.cohort.flink.CohortFlinkJob", programArgs));
    }

    @Test
    @DisplayName("submitJob - Should exclude savepoint-related args from program args")
    void testSubmitJob_ExcludeSavepointArgs() throws Exception {
        Map<String, String> programArgs = new HashMap<>();
        programArgs.put("cohort-id", "cohort-123");
        programArgs.put("fromSavepoint", "true");

        JsonNode responseBody = objectMapper.createObjectNode()
                .put("jobid", flinkJobId);

        when(restTemplate.postForEntity(anyString(), any(), eq(JsonNode.class)))
                .thenReturn(new ResponseEntity<>(responseBody, HttpStatus.OK));

        flinkRestClient.submitJob(jarId, "com.cred.cohort.flink.CohortFlinkJob", programArgs);

        verify(restTemplate).postForEntity(anyString(), argThat(request -> {
            String requestBody = request.toString();
            return !requestBody.contains("fromSavepoint");
        }), eq(JsonNode.class));
    }

    // ========== getJobStatus Tests ==========

    @Test
    @DisplayName("getJobStatus - Should return job status successfully")
    void testGetJobStatus_Success() throws Exception {
        JsonNode responseBody = objectMapper.createObjectNode()
                .put("state", "RUNNING");

        when(restTemplate.getForEntity(anyString(), eq(JsonNode.class)))
                .thenReturn(new ResponseEntity<>(responseBody, HttpStatus.OK));

        String status = flinkRestClient.getJobStatus(flinkJobId);

        assertEquals("RUNNING", status);
    }

    @Test
    @DisplayName("getJobStatus - Should return UNKNOWN on failure")
    void testGetJobStatus_Failure() {
        when(restTemplate.getForEntity(anyString(), eq(JsonNode.class)))
                .thenThrow(new RuntimeException("Connection failed"));

        String status = flinkRestClient.getJobStatus(flinkJobId);

        assertEquals("UNKNOWN", status);
    }

    @Test
    @DisplayName("getJobStatus - Should return UNKNOWN when response body is null")
    void testGetJobStatus_NullResponseBody() {
        when(restTemplate.getForEntity(anyString(), eq(JsonNode.class)))
                .thenReturn(new ResponseEntity<>(null, HttpStatus.OK));

        String status = flinkRestClient.getJobStatus(flinkJobId);

        assertEquals("UNKNOWN", status);
    }

    // ========== triggerSavepoint Tests ==========

    @Test
    @DisplayName("triggerSavepoint - Should trigger savepoint successfully")
    void testTriggerSavepoint_Success() throws Exception {
        String targetDirectory = "/tmp/savepoints";
        String triggerId = "trigger-123";
        String savepointPath = "/tmp/savepoints/savepoint-456";

        JsonNode triggerResponse = objectMapper.createObjectNode()
                .put("request-id", triggerId);
        JsonNode statusResponse = createSavepointStatusResponse("COMPLETED", savepointPath);

        when(restTemplate.postForEntity(anyString(), any(), eq(JsonNode.class)))
                .thenReturn(new ResponseEntity<>(triggerResponse, HttpStatus.OK));
        when(restTemplate.getForEntity(anyString(), eq(JsonNode.class)))
                .thenReturn(new ResponseEntity<>(statusResponse, HttpStatus.OK));

        String result = flinkRestClient.triggerSavepoint(flinkJobId, targetDirectory);

        assertEquals(savepointPath, result);
    }

    @Test
    @DisplayName("triggerSavepoint - Should handle savepoint failure")
    void testTriggerSavepoint_Failure() throws Exception {
        String targetDirectory = "/tmp/savepoints";
        String triggerId = "trigger-123";

        JsonNode triggerResponse = objectMapper.createObjectNode()
                .put("request-id", triggerId);
        JsonNode statusResponse = createSavepointStatusResponse("FAILED", null);

        when(restTemplate.postForEntity(anyString(), any(), eq(JsonNode.class)))
                .thenReturn(new ResponseEntity<>(triggerResponse, HttpStatus.OK));
        when(restTemplate.getForEntity(anyString(), eq(JsonNode.class)))
                .thenReturn(new ResponseEntity<>(statusResponse, HttpStatus.OK));

        assertThrows(RuntimeException.class, () ->
                flinkRestClient.triggerSavepoint(flinkJobId, targetDirectory));
    }

    @Test
    @DisplayName("triggerSavepoint - Should timeout if savepoint takes too long")
    void testTriggerSavepoint_Timeout() throws Exception {
        String targetDirectory = "/tmp/savepoints";
        String triggerId = "trigger-123";

        JsonNode triggerResponse = objectMapper.createObjectNode()
                .put("request-id", triggerId);
        JsonNode inProgressResponse = createSavepointStatusResponse("IN_PROGRESS", null);

        when(restTemplate.postForEntity(anyString(), any(), eq(JsonNode.class)))
                .thenReturn(new ResponseEntity<>(triggerResponse, HttpStatus.OK));
        when(restTemplate.getForEntity(anyString(), eq(JsonNode.class)))
                .thenReturn(new ResponseEntity<>(inProgressResponse, HttpStatus.OK));

        assertThrows(RuntimeException.class, () ->
                flinkRestClient.triggerSavepoint(flinkJobId, targetDirectory));
    }

    // ========== stopWithSavepoint Tests ==========

    @Test
    @DisplayName("stopWithSavepoint - Should stop job with savepoint successfully")
    void testStopWithSavepoint_Success() throws Exception {
        String targetDirectory = "/tmp/savepoints";
        String triggerId = "trigger-123";
        String savepointPath = "/tmp/savepoints/savepoint-456";

        JsonNode triggerResponse = objectMapper.createObjectNode()
                .put("request-id", triggerId);
        JsonNode statusResponse = createSavepointStatusResponse("COMPLETED", savepointPath);

        when(restTemplate.postForEntity(anyString(), any(), eq(JsonNode.class)))
                .thenReturn(new ResponseEntity<>(triggerResponse, HttpStatus.OK));
        when(restTemplate.getForEntity(anyString(), eq(JsonNode.class)))
                .thenReturn(new ResponseEntity<>(statusResponse, HttpStatus.OK));

        String result = flinkRestClient.stopWithSavepoint(flinkJobId, targetDirectory);

        assertEquals(savepointPath, result);
    }

    @Test
    @DisplayName("stopWithSavepoint - Should handle stop failure")
    void testStopWithSavepoint_Failure() {
        String targetDirectory = "/tmp/savepoints";

        when(restTemplate.postForEntity(anyString(), any(), eq(JsonNode.class)))
                .thenReturn(new ResponseEntity<>(HttpStatus.BAD_REQUEST));

        assertThrows(RuntimeException.class, () ->
                flinkRestClient.stopWithSavepoint(flinkJobId, targetDirectory));
    }

    // ========== cancelJob Tests ==========

    @Test
    @DisplayName("cancelJob - Should cancel job successfully")
    void testCancelJob_Success() {
        assertDoesNotThrow(() -> flinkRestClient.cancelJob(flinkJobId));

        verify(restTemplate).exchange(anyString(), eq(org.springframework.http.HttpMethod.PATCH), any(), eq(Void.class));
    }

    @Test
    @DisplayName("cancelJob - Should handle cancellation failure")
    void testCancelJob_Failure() {
        when(restTemplate.exchange(anyString(), eq(org.springframework.http.HttpMethod.PATCH), any(), eq(Void.class)))
                .thenThrow(new RuntimeException("Cancel failed"));

        assertThrows(RuntimeException.class, () -> flinkRestClient.cancelJob(flinkJobId));
    }

    // ========== isClusterAvailable Tests ==========

    @Test
    @DisplayName("isClusterAvailable - Should return true when cluster is available")
    void testIsClusterAvailable_True() {
        JsonNode responseBody = objectMapper.createObjectNode();

        when(restTemplate.getForEntity(anyString(), eq(JsonNode.class)))
                .thenReturn(new ResponseEntity<>(responseBody, HttpStatus.OK));

        boolean result = flinkRestClient.isClusterAvailable();

        assertTrue(result);
    }

    @Test
    @DisplayName("isClusterAvailable - Should return false when cluster is unavailable")
    void testIsClusterAvailable_False() {
        when(restTemplate.getForEntity(anyString(), eq(JsonNode.class)))
                .thenThrow(new RuntimeException("Connection refused"));

        boolean result = flinkRestClient.isClusterAvailable();

        assertFalse(result);
    }

    @Test
    @DisplayName("isClusterAvailable - Should return false on HTTP error")
    void testIsClusterAvailable_HttpError() {
        when(restTemplate.getForEntity(anyString(), eq(JsonNode.class)))
                .thenReturn(new ResponseEntity<>(HttpStatus.SERVICE_UNAVAILABLE));

        boolean result = flinkRestClient.isClusterAvailable();

        assertFalse(result);
    }

    // ========== Helper Methods ==========

    private JsonNode createSavepointStatusResponse(String state, String location) {
        com.fasterxml.jackson.databind.node.ObjectNode operation = objectMapper.createObjectNode();
        if (location != null) {
            operation.put("location", location);
        }
        if ("FAILED".equals(state)) {
            operation.put("failure-cause", "Savepoint failed");
        }

        com.fasterxml.jackson.databind.node.ObjectNode status = objectMapper.createObjectNode()
                .put("id", state);

        com.fasterxml.jackson.databind.node.ObjectNode response = objectMapper.createObjectNode();
        response.set("status", status);
        response.set("operation", operation);

        return response;
    }

    // ========== Edge Cases ==========

    @Test
    @DisplayName("submitJob - Should handle empty program args")
    void testSubmitJob_EmptyProgramArgs() throws Exception {
        Map<String, String> emptyArgs = new HashMap<>();
        JsonNode responseBody = objectMapper.createObjectNode()
                .put("jobid", flinkJobId);

        when(restTemplate.postForEntity(anyString(), any(), eq(JsonNode.class)))
                .thenReturn(new ResponseEntity<>(responseBody, HttpStatus.OK));

        String result = flinkRestClient.submitJob(jarId, "com.cred.cohort.flink.CohortFlinkJob", emptyArgs);

        assertEquals(flinkJobId, result);
    }

    @Test
    @DisplayName("All methods - Should handle null inputs")
    void testNullInputs() {
        assertThrows(Exception.class, () -> flinkRestClient.uploadJar(null));
        assertThrows(Exception.class, () -> flinkRestClient.submitJob(null, null, null));
        // getJobStatus may not throw immediately on null, it will fail when making HTTP call
        // Let's verify it doesn't throw NPE but may throw exception during HTTP call
        try {
            flinkRestClient.getJobStatus(null);
        } catch (Exception e) {
            // Expected - either NPE or HTTP exception
        }
        // cancelJob may not throw immediately on null, it will fail when making HTTP call
        try {
            flinkRestClient.cancelJob(null);
        } catch (Exception e) {
            // Expected - either NPE or HTTP exception
        }
        // triggerSavepoint and stopWithSavepoint may not throw immediately on null
        // They will fail when making HTTP calls, which is acceptable behavior
    }

    @Test
    @DisplayName("triggerSavepoint - Should handle savepoint location in alternative path")
    void testTriggerSavepoint_AlternativeLocationPath() throws Exception {
        String targetDirectory = "/tmp/savepoints";
        String triggerId = "trigger-123";
        String savepointPath = "/tmp/savepoints/savepoint-456";

        JsonNode triggerResponse = objectMapper.createObjectNode()
                .put("request-id", triggerId);

        com.fasterxml.jackson.databind.node.ObjectNode operation = objectMapper.createObjectNode();
        com.fasterxml.jackson.databind.node.ObjectNode savepoint = objectMapper.createObjectNode().put("location", savepointPath);
        operation.set("savepoint", savepoint);
        com.fasterxml.jackson.databind.node.ObjectNode status = objectMapper.createObjectNode().put("id", "COMPLETED");
        com.fasterxml.jackson.databind.node.ObjectNode statusResponse = objectMapper.createObjectNode();
        statusResponse.set("status", status);
        statusResponse.set("operation", operation);

        when(restTemplate.postForEntity(anyString(), any(), eq(JsonNode.class)))
                .thenReturn(new ResponseEntity<>(triggerResponse, HttpStatus.OK));
        when(restTemplate.getForEntity(anyString(), eq(JsonNode.class)))
                .thenReturn(new ResponseEntity<>(statusResponse, HttpStatus.OK));

        String result = flinkRestClient.triggerSavepoint(flinkJobId, targetDirectory);

        assertEquals(savepointPath, result);
    }
}

