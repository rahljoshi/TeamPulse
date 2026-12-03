package com.teampulse.tracking.event;

import static org.assertj.core.api.Assertions.assertThat;

import com.teampulse.tracking.config.TrackingProperties;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import org.junit.jupiter.api.Test;

class StreakDayTest {

  @Test
  void defaultZoneIsUtcAndKolkataMovesTheMorningBefore0530() {
    TrackingProperties properties = new TrackingProperties();
    assertThat(properties.streakZoneId()).isEqualTo(ZoneId.of("UTC"));

    Instant beforeLocalMidnight = Instant.parse("2026-12-02T23:30:00Z");
    assertThat(StreakDay.activityDate(beforeLocalMidnight, ZoneId.of("UTC")))
        .isEqualTo(LocalDate.parse("2026-12-02"));
    assertThat(StreakDay.activityDate(beforeLocalMidnight, ZoneId.of("Asia/Kolkata")))
        .isEqualTo(LocalDate.parse("2026-12-03"));

    properties.setStreakZone("Asia/Kolkata");
    assertThat(properties.streakZoneId()).isEqualTo(ZoneId.of("Asia/Kolkata"));
  }
}
