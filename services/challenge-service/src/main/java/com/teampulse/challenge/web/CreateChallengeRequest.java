package com.teampulse.challenge.web;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

public record CreateChallengeRequest(
    @NotBlank @Size(max = 120) String title,
    @NotBlank @Size(max = 64) String activityType,
    @NotNull LocalDate startDate,
    @NotNull LocalDate endDate) {}
