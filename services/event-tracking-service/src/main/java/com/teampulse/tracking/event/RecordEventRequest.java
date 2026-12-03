package com.teampulse.tracking.event;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record RecordEventRequest(
    @NotNull UUID habitId,
    UUID challengeId,
    @NotBlank @Size(max = 64) String activityType,
    @NotNull @DecimalMin(value = "0") BigDecimal value,
    @NotNull Instant occurredAt) {}
