package com.cred.cohort.query.controller;

import com.cred.cohort.common.dto.MembershipResponse;
import com.cred.cohort.query.dto.BatchMembershipRequest;
import com.cred.cohort.query.service.MembershipQueryService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class MembershipController {

    private final MembershipQueryService queryService;

    /**
     * Get all active cohorts for a user.
     */
    @GetMapping("/users/{userId}/cohorts")
    public ResponseEntity<MembershipResponse> getUserCohorts(@PathVariable("userId") String userId) {
        return ResponseEntity.ok(queryService.getUserCohorts(userId));
    }

    /**
     * Check if user belongs to a specific cohort.
     */
    @GetMapping("/users/{userId}/cohorts/{cohortId}")
    public ResponseEntity<Map<String, Object>> checkMembership(
            @PathVariable("userId") String userId,
            @PathVariable("cohortId") String cohortId) {
        boolean isMember = queryService.isMember(userId, cohortId);
        return ResponseEntity.ok(Map.of(
            "userId", userId,
            "cohortId", cohortId,
            "isMember", isMember
        ));
    }

    /**
     * Batch check memberships for multiple users.
     */
    @PostMapping("/memberships/batch")
    public ResponseEntity<Map<String, MembershipResponse>> batchGetMemberships(
            @Valid @RequestBody BatchMembershipRequest request) {
        return ResponseEntity.ok(queryService.batchGetMemberships(request.getUserIds()));
    }

    /**
     * Check multiple users against a specific cohort.
     */
    @PostMapping("/cohorts/{cohortId}/members/check")
    public ResponseEntity<Map<String, Boolean>> batchCheckCohort(
            @PathVariable("cohortId") String cohortId,
            @Valid @RequestBody BatchMembershipRequest request) {
        return ResponseEntity.ok(queryService.batchCheckCohort(cohortId, request.getUserIds()));
    }

    /**
     * Get all members of a specific cohort.
     */
    @GetMapping("/cohorts/{cohortId}/members")
    public ResponseEntity<Map<String, Object>> getCohortMembers(@PathVariable("cohortId") String cohortId) {
        List<MembershipQueryService.CohortMemberResponse> members = queryService.getCohortMembers(cohortId);
        return ResponseEntity.ok(Map.of("members", members));
    }
}

