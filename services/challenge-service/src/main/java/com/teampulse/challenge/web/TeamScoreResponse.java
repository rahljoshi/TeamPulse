package com.teampulse.challenge.web;

import java.math.BigDecimal;
import java.util.UUID;

public record TeamScoreResponse(UUID teamId, BigDecimal score) {}
