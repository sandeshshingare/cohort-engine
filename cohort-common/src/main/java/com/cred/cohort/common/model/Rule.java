package com.cred.cohort.common.model;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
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
public class Rule {

    @NotNull(message = "Window is required")
    @Valid
    private Window window;

    @NotEmpty(message = "At least one event group is required")
    @Size(max = 10, message = "Maximum 10 event groups allowed")
    @Valid
    private List<EventGroup> groups;

    @Builder.Default
    private MatchType match = MatchType.ALL;
}
