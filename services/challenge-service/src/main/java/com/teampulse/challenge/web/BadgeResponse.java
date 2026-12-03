package com.teampulse.challenge.web;

import java.time.Instant;
import java.util.UUID;

public record BadgeResponse(UUID id, String code, String name, Instant awardedAt) {}
