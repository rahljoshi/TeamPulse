package com.teampulse.tracking.event;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SpecVersion;
import com.teampulse.tracking.config.TrackingProperties;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;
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

  @Test
  void activityDateAt2000UtcInKolkataIsTheNextDay() throws Exception {
    Instant occurredAt = Instant.parse("2026-12-02T20:00:00Z");
    ActivityEventEntity event =
        new ActivityEventEntity(
            UUID.randomUUID(),
            UUID.randomUUID(),
            UUID.randomUUID(),
            UUID.randomUUID(),
            null,
            "RUN",
            new BigDecimal("1"),
            occurredAt,
            "kolkata",
            occurredAt);
    ActivityCompletedPayload payload =
        ActivityCompletedPayload.from(event, ZoneId.of("Asia/Kolkata"));
    assertThat(payload.activityDate()).isEqualTo("2026-12-03");

    ObjectMapper json =
        new ObjectMapper()
            .registerModule(new JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
    JsonNode body = json.valueToTree(payload);
    assertThat(body.get("activityDate").asText()).isEqualTo("2026-12-03");
    assertThat(schemaViolations(json, body)).isEmpty();
  }

  private static java.util.Set<com.networknt.schema.ValidationMessage> schemaViolations(
      ObjectMapper json, JsonNode body) throws Exception {
    Path dir = Path.of("").toAbsolutePath();
    Path candidate = null;
    while (dir != null) {
      Path possible =
          dir.resolve("contracts").resolve("events").resolve("activity-completed.schema.json");
      if (Files.isRegularFile(possible)) {
        candidate = possible;
        break;
      }
      dir = dir.getParent();
    }
    ObjectNode schemaNode = (ObjectNode) json.readTree(Files.readString(candidate));
    schemaNode.remove("$id");
    return JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012)
        .getSchema(schemaNode)
        .validate(body);
  }
}
