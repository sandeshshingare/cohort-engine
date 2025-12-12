package com.cred.cohort.simulator.model;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ReferralEvent {

    @JsonProperty("event_id")
    private String eventId;

    @JsonProperty("user_id")
    private String userId;

    @JsonProperty("event_time")
    private long eventTime;

    @JsonProperty("referred_user_id")
    private String referredUserId;

    private String status;

    @JsonProperty("bonus_coins")
    private int bonusCoins;
}

