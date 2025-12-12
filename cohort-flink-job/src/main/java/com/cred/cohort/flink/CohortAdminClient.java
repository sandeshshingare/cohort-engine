package com.cred.cohort.flink;

import com.cred.cohort.common.dto.CohortResponse;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import lombok.extern.slf4j.Slf4j;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

import java.io.IOException;
import java.util.concurrent.TimeUnit;

@Slf4j
public class CohortAdminClient {

    private final String baseUrl;
    private final OkHttpClient httpClient;
    private final ObjectMapper objectMapper;

    private static final int MAX_RETRIES = 10;
    private static final long RETRY_DELAY_MS = 1000;

    public CohortAdminClient(String baseUrl) {
        this.baseUrl = baseUrl;
        
        // Configure connection pool for OkHttpClient
        okhttp3.ConnectionPool connectionPool = new okhttp3.ConnectionPool(
            50, // maxIdleConnections
            5, TimeUnit.MINUTES // keepAliveDuration
        );
        
        this.httpClient = new OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .writeTimeout(30, TimeUnit.SECONDS)
                .connectionPool(connectionPool)
                .retryOnConnectionFailure(true)
                .build();
        this.objectMapper = new ObjectMapper();
        this.objectMapper.registerModule(new JavaTimeModule());
        this.objectMapper.configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
    }

    public CohortResponse getCohort(String cohortId) {
        if (cohortId == null || cohortId.isBlank()) {
            throw new IllegalArgumentException("Cohort ID cannot be null or blank");
        }
        
        String url = baseUrl + "/api/v1/cohorts/" + cohortId;
        log.info("Fetching cohort from: {}", url);

        // Retry logic to handle race condition during cohort creation
        for (int attempt = 1; attempt <= MAX_RETRIES; attempt++) {
            try {
                CohortResponse response = fetchCohort(url);
                if (response != null) {
                    return response;
                }
                
                if (attempt < MAX_RETRIES) {
                    log.warn("Cohort not found (attempt {}/{}), retrying in {}ms...", 
                        attempt, MAX_RETRIES, RETRY_DELAY_MS);
                    Thread.sleep(RETRY_DELAY_MS);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new RuntimeException("Interrupted while fetching cohort", e);
            } catch (Exception e) {
                if (attempt < MAX_RETRIES) {
                    log.warn("Error fetching cohort (attempt {}/{}): {}, retrying...", 
                        attempt, MAX_RETRIES, e.getMessage());
                    try {
                        Thread.sleep(RETRY_DELAY_MS);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        throw new RuntimeException("Interrupted during retry", ie);
                    }
                } else {
                    log.error("Failed to fetch cohort after {} attempts", MAX_RETRIES, e);
                    throw new RuntimeException("Failed to fetch cohort after " + MAX_RETRIES + " attempts", e);
                }
            }
        }
        
        log.error("Failed to fetch cohort after {} attempts", MAX_RETRIES);
        throw new RuntimeException("Cohort not found: " + cohortId);
    }

    private CohortResponse fetchCohort(String url) {
        Request request = new Request.Builder()
                .url(url)
                .get()
                .build();

        try (Response response = httpClient.newCall(request).execute()) {
            if (response.code() == 404) {
                log.warn("Cohort not found (404)");
                return null;
            }
            
            if (!response.isSuccessful()) {
                log.error("Failed to fetch cohort: HTTP {}", response.code());
                return null;
            }

            String body = response.body().string();
            log.debug("Cohort response: {}", body);
            
            return objectMapper.readValue(body, CohortResponse.class);
        } catch (IOException e) {
            log.error("Failed to fetch cohort definition", e);
            throw new RuntimeException("Failed to fetch cohort", e);
        }
    }
}
