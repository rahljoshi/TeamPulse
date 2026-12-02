package com.teampulse.habit.habit;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.UUID;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record HabitResponse(
    UUID id,
    UUID ownerId,
    UUID teamId,
    String title,
    String activityType,
    Visibility visibility,
    Integer targetPerWeek,
    Instant createdAt,
    Boolean archived) {

  static HabitResponse full(HabitEntity habit) {
    return new HabitResponse(
        habit.getId(),
        habit.getOwnerId(),
        habit.getTeamId(),
        habit.getTitle(),
        habit.getActivityType(),
        habit.getVisibility(),
        habit.getTargetPerWeek(),
        habit.getCreatedAt(),
        habit.isArchived());
  }

  static HabitResponse titleOnly(HabitEntity habit) {
    return new HabitResponse(
        habit.getId(),
        null,
        habit.getTeamId(),
        habit.getTitle(),
        null,
        habit.getVisibility(),
        null,
        null,
        null);
  }
}
