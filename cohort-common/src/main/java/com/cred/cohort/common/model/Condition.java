package com.cred.cohort.common.model;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
public class Condition {

    @NotNull(message = "Aggregate function is required")
    private AggregateFunc fn;

    private String field; // Required for SUM, AVG, MIN, MAX

    @NotNull(message = "Comparison operator is required")
    private CompareOp op;

    @NotNull(message = "Threshold value is required")
    private Double value;
}
