package com.cred.cohort.query.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class BatchMembershipRequest {

    @NotEmpty(message = "User IDs list cannot be empty")
    @Size(max = 100, message = "Maximum 100 users per batch request")
    private List<String> userIds;
}

