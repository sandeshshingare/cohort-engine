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
public class RewardRedemptionEvent {

    @JsonProperty("event_id")
    private String eventId;

    @JsonProperty("user_id")
    private String userId;

    @JsonProperty("event_time")
    private long eventTime;

    @JsonProperty("reward_type")
    private String rewardType;

    @JsonProperty("coins_spent")
    private int coinsSpent;

    @JsonProperty("reward_value")
    private int rewardValue;

    private String partner;
}

