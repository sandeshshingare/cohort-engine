package com.cred.cohort.common.model;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
public class EventGroup {

    @NotBlank(message = "Event type is required")
    private String event;

    @Valid
    private List<Filter> filter;

    @NotEmpty(message = "At least one having condition is required")
    @Size(max = 5, message = "Maximum 5 having conditions per group")
    @Valid
    private List<Condition> having;

    @Builder.Default
    private MatchType match = MatchType.ALL;
}
