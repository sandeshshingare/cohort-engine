package com.cred.cohort.admin.controller;

import com.cred.cohort.admin.service.CohortService;
import com.cred.cohort.common.dto.CohortResponse;
import com.cred.cohort.common.model.CohortDefinition;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/cohorts")
@RequiredArgsConstructor
public class CohortController {

    private final CohortService cohortService;

    @PostMapping
    public ResponseEntity<CohortResponse> createCohort(
            @Valid @RequestBody CohortDefinition definition,
            @RequestHeader(value = "X-User-Id", defaultValue = "system") String userId) {
        CohortResponse response = cohortService.createCohort(definition, userId);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping("/{id}")
    public ResponseEntity<CohortResponse> getCohort(@PathVariable("id") UUID id) {
        return ResponseEntity.ok(cohortService.getCohort(id));
    }

    @GetMapping
    public ResponseEntity<List<CohortResponse>> listCohorts() {
        return ResponseEntity.ok(cohortService.listCohorts());
    }

    @PostMapping("/{id}/pause")
    public ResponseEntity<Void> pauseCohort(@PathVariable("id") UUID id) {
        cohortService.pauseCohort(id);
        return ResponseEntity.accepted().build();
    }

    @PostMapping("/{id}/resume")
    public ResponseEntity<Void> resumeCohort(@PathVariable("id") UUID id) {
        cohortService.resumeCohort(id);
        return ResponseEntity.accepted().build();
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteCohort(@PathVariable("id") UUID id) {
        cohortService.deleteCohort(id);
        return ResponseEntity.accepted().build();
    }
}

