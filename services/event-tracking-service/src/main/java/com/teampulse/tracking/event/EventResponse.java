package com.teampulse.tracking.event;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record EventResponse(
    UUID id,
    UUID userId,
    UUID teamId,
    UUID habitId,
    UUID challengeId,
    String activityType,
    BigDecimal value,
    Instant occurredAt) {

  static EventResponse from(ActivityEventEntity event) {
    return new EventResponse(
        event.getId(),
        event.getUserId(),
        event.getTeamId(),
        event.getHabitId(),
        event.getChallengeId(),
        event.getActivityType(),
        event.getValue(),
        event.getOccurredAt());
  }
}
