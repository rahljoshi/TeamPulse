package com.teampulse.tracking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.networknt.schema.JsonSchema;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SpecVersion;
import com.teampulse.tracking.event.ActivityEventRepository;
import com.teampulse.tracking.outbox.FakeOutboxTransport;
import com.teampulse.tracking.outbox.OutboxPublisher;
import com.teampulse.tracking.outbox.OutboxRepository;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest(properties = "spring.task.scheduling.enabled=false")
@AutoConfigureMockMvc
@Import(EventTrackingIntegrationTest.OutboxTestConfig.class)
@Testcontainers
class EventTrackingIntegrationTest {

  private static final KeyPair KEYS = TestJwt.generate();

  @Container
  static final PostgreSQLContainer<?> POSTGRES =
      new PostgreSQLContainer<>("postgres:16-alpine")
          .withUsername("teampulse")
          .withDatabaseName("teampulse");

  @DynamicPropertySource
  static void datasource(DynamicPropertyRegistry registry) {
    registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
    registry.add("spring.datasource.username", POSTGRES::getUsername);
    registry.add("spring.datasource.password", POSTGRES::getPassword);
    registry.add("teampulse.security.public-key-pem", () -> TestJwt.publicPem(KEYS));
    registry.add("spring.task.scheduling.enabled", () -> "false");
  }

  @Autowired private MockMvc mockMvc;
  @Autowired private ObjectMapper json;
  @Autowired private ActivityEventRepository events;
  @Autowired private OutboxRepository outbox;
  @Autowired private OutboxPublisher publisher;
  @Autowired private FakeOutboxTransport transport;

  @BeforeEach
  void resetTransport() {
    transport.reset();
    for (int i = 0; i < 20; i++) {
      boolean pending = outbox.findAll().stream().anyMatch(row -> row.getPublishedAt() == null);
      if (!pending) {
        break;
      }
      publisher.publishPending();
    }
    transport.reset();
  }

  @Test
  void duplicateKeyCreatesOneRowAndAnotherUserGetsASeparateRow() throws Exception {
    UUID user = UUID.randomUUID();
    UUID other = UUID.randomUUID();
    UUID team = UUID.randomUUID();
    UUID habit = UUID.randomUUID();
    String first = record(user, team, habit, "same-key", "RUN", "1.5", null, Instant.now());
    String replay =
        mockMvc
            .perform(
                post("/events")
                    .header(HttpHeaders.AUTHORIZATION, bearer(user, team))
                    .header("Idempotency-Key", "same-key")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(body(habit, "RUN", "9", null, Instant.now())))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertThat(json.readTree(replay).get("id").asText())
        .isEqualTo(json.readTree(first).get("id").asText());
    assertThat(json.readTree(replay).get("value").decimalValue()).isEqualByComparingTo("1.5");
    assertThat(events.countByUserId(user)).isEqualTo(1);
    assertThat(outbox.count()).isGreaterThanOrEqualTo(1);
    assertThat(outbox.findById(UUID.fromString(json.readTree(first).get("id").asText())))
        .isPresent();

    record(other, team, habit, "same-key", "RUN", "2", null, Instant.now());
    assertThat(events.countByIdempotencyKey("same-key")).isEqualTo(2);
    assertThat(events.countByUserId(other)).isEqualTo(1);
  }

  @Test
  void bodyCannotSetUserOrTeamAndAnonymousIsUnauthorized() throws Exception {
    UUID user = UUID.randomUUID();
    UUID team = UUID.randomUUID();
    UUID habit = UUID.randomUUID();
    mockMvc
        .perform(
            post("/events")
                .header(HttpHeaders.AUTHORIZATION, bearer(user, team))
                .header("Idempotency-Key", "reject-user")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"userId\":\""
                        + UUID.randomUUID()
                        + "\",\"habitId\":\""
                        + habit
                        + "\",\"activityType\":\"RUN\",\"value\":1,\"occurredAt\":\""
                        + Instant.now()
                        + "\"}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error").value("rejected_field"));
    mockMvc
        .perform(
            post("/events")
                .header(HttpHeaders.AUTHORIZATION, bearer(user, team))
                .header("Idempotency-Key", "reject-team")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"teamId\":\""
                        + UUID.randomUUID()
                        + "\",\"habitId\":\""
                        + habit
                        + "\",\"activityType\":\"RUN\",\"value\":1,\"occurredAt\":\""
                        + Instant.now()
                        + "\"}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error").value("rejected_field"));
    mockMvc
        .perform(
            post("/events")
                .contentType(MediaType.APPLICATION_JSON)
                .header("Idempotency-Key", "anon")
                .content(body(habit, "RUN", "1", null, Instant.now())))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.error").value("unauthorized"));
    mockMvc.perform(get("/events/me")).andExpect(status().isUnauthorized());
    mockMvc
        .perform(
            post("/events")
                .header(HttpHeaders.AUTHORIZATION, bearer(user, null))
                .header("Idempotency-Key", "no-team")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body(habit, "RUN", "1", null, Instant.now())))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error").value("team_required"));
  }

  @Test
  void occurredAtWindowAndMineFiltersStayOnTheCaller() throws Exception {
    UUID user = UUID.randomUUID();
    UUID other = UUID.randomUUID();
    UUID team = UUID.randomUUID();
    UUID habit = UUID.randomUUID();
    Instant now = Instant.now().truncatedTo(ChronoUnit.MILLIS);
    record(user, team, habit, "run", "RUN", "1", null, now);
    record(other, team, habit, "other-run", "RUN", "1", null, now);
    record(user, team, habit, "walk", "WALK", "3", null, now.minus(1, ChronoUnit.DAYS));

    mockMvc
        .perform(
            post("/events")
                .header(HttpHeaders.AUTHORIZATION, bearer(user, team))
                .header("Idempotency-Key", "future")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body(habit, "RUN", "1", null, now.plus(10, ChronoUnit.MINUTES))))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error").value("occurred_at_future"));
    mockMvc
        .perform(
            post("/events")
                .header(HttpHeaders.AUTHORIZATION, bearer(user, team))
                .header("Idempotency-Key", "old")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body(habit, "RUN", "1", null, now.minus(8, ChronoUnit.DAYS))))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error").value("occurred_at_too_old"));
    mockMvc
        .perform(
            post("/events")
                .header(HttpHeaders.AUTHORIZATION, bearer(user, team))
                .header("Idempotency-Key", "negative")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body(habit, "RUN", "-1", null, now)))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error").value("validation"));

    JsonNode mine =
        json.readTree(
            mockMvc
                .perform(get("/events/me").header(HttpHeaders.AUTHORIZATION, bearer(user, team)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString());
    assertThat(mine).hasSize(2);
    assertThat(mine.toString()).doesNotContain(other.toString());
    JsonNode runs =
        json.readTree(
            mockMvc
                .perform(
                    get("/events/me")
                        .param("activityType", "run")
                        .param(
                            "from", now.atZone(java.time.ZoneOffset.UTC).toLocalDate().toString())
                        .param("to", now.atZone(java.time.ZoneOffset.UTC).toLocalDate().toString())
                        .header(HttpHeaders.AUTHORIZATION, bearer(user, team)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString());
    assertThat(runs).hasSize(1);
    assertThat(runs.get(0).get("activityType").asText()).isEqualTo("RUN");
    assertThat(runs.get(0).get("userId").asText()).isEqualTo(user.toString());
  }

  @Test
  void activityCompletedPayloadMatchesContract() throws Exception {
    UUID user = UUID.randomUUID();
    UUID team = UUID.randomUUID();
    UUID habit = UUID.randomUUID();
    UUID challenge = UUID.randomUUID();
    String created = record(user, team, habit, "contract", "RUN", "2.5", challenge, Instant.now());
    UUID id = UUID.fromString(json.readTree(created).get("id").asText());
    JsonNode payload = json.readTree(outbox.findById(id).orElseThrow().getPayloadJson());
    assertThat(payload.has("challengeId")).isTrue();
    assertThat(payload.has("userId")).isTrue();
    assertThat(validate(payload)).isEmpty();

    String withoutChallenge =
        record(user, team, habit, "contract-plain", "RUN", "1", null, Instant.now());
    UUID plainId = UUID.fromString(json.readTree(withoutChallenge).get("id").asText());
    JsonNode plain = json.readTree(outbox.findById(plainId).orElseThrow().getPayloadJson());
    assertThat(plain.has("challengeId")).isFalse();
    assertThat(validate(plain)).isEmpty();
  }

  @Test
  void outboxSurvivesAFailedPublishAndRetriesPartialFailures() throws Exception {
    UUID user = UUID.randomUUID();
    UUID team = UUID.randomUUID();
    UUID habit = UUID.randomUUID();
    String created = record(user, team, habit, "kill", "RUN", "1", null, Instant.now());
    UUID id = UUID.fromString(json.readTree(created).get("id").asText());
    transport.failNext(new IllegalStateException("killed"));
    assertThatThrownBy(() -> publisher.publishPending())
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("killed");
    assertThat(outbox.findById(id).orElseThrow().getPublishedAt()).isNull();

    publisher.publishPending();
    assertThat(outbox.findById(id).orElseThrow().getPublishedAt()).isNotNull();
    assertThat(transport.attempts()).containsExactly(id);

    String second = record(user, team, habit, "partial-a", "RUN", "1", null, Instant.now());
    String third = record(user, team, habit, "partial-b", "RUN", "1", null, Instant.now());
    UUID secondId = UUID.fromString(json.readTree(second).get("id").asText());
    UUID thirdId = UUID.fromString(json.readTree(third).get("id").asText());
    transport.reset();
    transport.script(List.of(true, false));
    publisher.publishPending();
    assertThat(outbox.findById(secondId).orElseThrow().getPublishedAt()).isNotNull();
    assertThat(outbox.findById(thirdId).orElseThrow().getPublishedAt()).isNull();
    publisher.publishPending();
    assertThat(outbox.findById(thirdId).orElseThrow().getPublishedAt()).isNotNull();
    assertThat(transport.attempts()).containsExactly(secondId, thirdId, thirdId);
  }

  @Test
  void skipLockedKeepsASecondPublisherFromDoubleSending() throws Exception {
    UUID user = UUID.randomUUID();
    UUID team = UUID.randomUUID();
    String created = record(user, team, UUID.randomUUID(), "lock", "RUN", "1", null, Instant.now());
    UUID id = UUID.fromString(json.readTree(created).get("id").asText());
    CountDownLatch entered = new CountDownLatch(1);
    CountDownLatch release = new CountDownLatch(1);
    transport.blockFirstSend(entered, release);
    Thread first = new Thread(publisher::publishPending);
    first.start();
    assertThat(entered.await(5, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
    publisher.publishPending();
    assertThat(transport.attempts()).isEmpty();
    release.countDown();
    first.join(5000);
    assertThat(transport.attempts()).containsExactly(id);
    assertThat(outbox.findById(id).orElseThrow().getPublishedAt()).isNotNull();
  }

  private String record(
      UUID user,
      UUID team,
      UUID habit,
      String key,
      String activityType,
      String value,
      UUID challenge,
      Instant occurredAt)
      throws Exception {
    MvcResult result =
        mockMvc
            .perform(
                post("/events")
                    .header(HttpHeaders.AUTHORIZATION, bearer(user, team))
                    .header("Idempotency-Key", key)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(body(habit, activityType, value, challenge, occurredAt)))
            .andExpect(status().isCreated())
            .andReturn();
    return result.getResponse().getContentAsString();
  }

  private static String body(
      UUID habit, String activityType, String value, UUID challenge, Instant occurredAt) {
    String challengeField = challenge == null ? "" : ",\"challengeId\":\"" + challenge + "\"";
    return "{\"habitId\":\""
        + habit
        + "\",\"activityType\":\""
        + activityType
        + "\",\"value\":"
        + value
        + challengeField
        + ",\"occurredAt\":\""
        + occurredAt
        + "\"}";
  }

  private static String bearer(UUID userId, UUID teamId) {
    return "Bearer " + TestJwt.token(KEYS, userId, teamId);
  }

  private java.util.Set<com.networknt.schema.ValidationMessage> validate(JsonNode payload)
      throws Exception {
    ObjectNode schemaNode = (ObjectNode) json.readTree(Files.readString(contract()));
    schemaNode.remove("$id");
    JsonSchema schema =
        JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012).getSchema(schemaNode);
    return schema.validate(payload);
  }

  private static Path contract() {
    Path dir = Path.of("").toAbsolutePath();
    while (dir != null) {
      Path candidate =
          dir.resolve("contracts").resolve("events").resolve("activity-completed.schema.json");
      if (Files.isRegularFile(candidate)) {
        return candidate;
      }
      dir = dir.getParent();
    }
    throw new IllegalStateException("activity-completed schema not found");
  }

  @TestConfiguration
  static class OutboxTestConfig {
    @Bean
    @Primary
    FakeOutboxTransport fakeOutboxTransport() {
      return new FakeOutboxTransport();
    }
  }
}
