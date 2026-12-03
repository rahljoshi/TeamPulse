package com.teampulse.tracking.event;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

public final class StreakDay {

  private StreakDay() {}

  public static LocalDate activityDate(Instant occurredAt, ZoneId zone) {
    return occurredAt.atZone(zone).toLocalDate();
  }
}
