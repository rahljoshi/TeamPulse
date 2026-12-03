package com.teampulse.tracking.event;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneId;
import java.util.UUID;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record ActivityCompletedPayload(
    UUID eventId,
    UUID userId,
    UUID teamId,
    UUID habitId,
    UUID challengeId,
    String activityType,
    BigDecimal value,
    Instant occurredAt,
    String activityDate) {

  static ActivityCompletedPayload from(ActivityEventEntity event, ZoneId zone) {
    return new ActivityCompletedPayload(
        event.getId(),
        event.getUserId(),
        event.getTeamId(),
        event.getHabitId(),
        event.getChallengeId(),
        event.getActivityType(),
        event.getValue(),
        event.getOccurredAt(),
        StreakDay.activityDate(event.getOccurredAt(), zone).toString());
  }
}
