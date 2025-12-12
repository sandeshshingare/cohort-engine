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
public class GameEvent {

    @JsonProperty("event_id")
    private String eventId;

    @JsonProperty("user_id")
    private String userId;

    @JsonProperty("event_time")
    private long eventTime;

    @JsonProperty("game_type")
    private String gameType;  // jackpot_spin, scratch_card

    @JsonProperty("game_id")
    private String gameId;

    private String result;  // win, lose

    @JsonProperty("coins_won")
    private int coinsWon;

    @JsonProperty("jackpot_id")
    private String jackpotId;
}

