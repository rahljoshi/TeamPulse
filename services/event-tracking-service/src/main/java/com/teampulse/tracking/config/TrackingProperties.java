package com.teampulse.tracking.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "teampulse.tracking")
public class TrackingProperties {

  private Duration occurredAtFutureTolerance = Duration.ofMinutes(2);
  private Duration occurredAtMaxAge = Duration.ofDays(7);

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
}
