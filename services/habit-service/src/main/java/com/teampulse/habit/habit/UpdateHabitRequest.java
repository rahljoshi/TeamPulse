package com.teampulse.habit.habit;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

public record UpdateHabitRequest(
    @Size(max = 120) String title,
    @Size(max = 64) String activityType,
    Visibility visibility,
    @Min(1) @Max(7) Integer targetPerWeek,
    Boolean archived) {}
