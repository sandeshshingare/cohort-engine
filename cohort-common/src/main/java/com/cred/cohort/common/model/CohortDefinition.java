package com.cred.cohort.common.model;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
public class CohortDefinition {

    @NotBlank(message = "Cohort name is required")
    @Pattern(regexp = "^[a-z0-9][a-z0-9-]{0,62}[a-z0-9]$", message = "Invalid cohort name format")
    private String name;

    private String description;

    @NotNull(message = "Rule is required")
    @Valid
    private Rule rule;

    @Min(value = 60, message = "TTL must be at least 60 seconds")
    @Max(value = 2592000, message = "TTL cannot exceed 30 days (2592000 seconds)")
    private Integer ttlSeconds;
}
