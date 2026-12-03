package com.teampulse.challenge.web;

import java.time.LocalDate;
import java.util.UUID;

public record ChallengeResponse(
    UUID id,
    String title,
    String activityType,
    LocalDate startDate,
    LocalDate endDate,
    String status) {}
