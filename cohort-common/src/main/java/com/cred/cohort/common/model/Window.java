package com.cred.cohort.common.model;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
public class Window {

    @NotNull(message = "Window type is required")
    private WindowType type;

    @Positive(message = "Window size must be positive")
    private int size;

    @NotNull(message = "Time unit is required")
    private TimeUnit unit;

    private Integer slide; // Required for SLIDING windows
}
