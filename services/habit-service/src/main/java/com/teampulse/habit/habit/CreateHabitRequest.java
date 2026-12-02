package com.teampulse.habit.habit;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CreateHabitRequest(
    @NotBlank @Size(max = 120) String title,
    @NotBlank @Size(max = 64) String activityType,
    @NotNull Visibility visibility,
    @NotNull @Min(1) @Max(7) Integer targetPerWeek) {}
