package com.teampulse.tracking.config;

import java.time.Duration;
import java.time.ZoneId;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "teampulse.tracking")
public class TrackingProperties {

  private Duration occurredAtFutureTolerance = Duration.ofMinutes(2);
  private Duration occurredAtMaxAge = Duration.ofDays(7);
  private String streakZone = "UTC";

  public Duration getOccurredAtFutureTolerance() {
    return occurredAtFutureTolerance;
  }

  public void setOccurredAtFutureTolerance(Duration occurredAtFutureTolerance) {
    this.occurredAtFutureTolerance = occurredAtFutureTolerance;
  }

  public Duration getOccurredAtMaxAge() {
    return occurredAtMaxAge;
  }

  public void setOccurredAtMaxAge(Duration occurredAtMaxAge) {
    this.occurredAtMaxAge = occurredAtMaxAge;
  }

  public String getStreakZone() {
    return streakZone;
  }

  public void setStreakZone(String streakZone) {
    this.streakZone = streakZone;
  }

  public ZoneId streakZoneId() {
    String zone = streakZone == null || streakZone.isBlank() ? "UTC" : streakZone.trim();
    return ZoneId.of(zone);
  }
}
