package com.cred.cohort.simulator.model;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BillPaymentEvent {

    @JsonProperty("event_id")
    private String eventId;

    @JsonProperty("user_id")
    private String userId;

    @JsonProperty("event_time")
    private long eventTime;

    private BigDecimal amount;

    private String status;

    @JsonProperty("biller_id")
    private String billerId;

    @JsonProperty("biller_category")
    private String billerCategory;

    @JsonProperty("payment_method")
    private String paymentMethod;
}

