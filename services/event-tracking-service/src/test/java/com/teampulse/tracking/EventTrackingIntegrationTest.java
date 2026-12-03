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
import com.teampulse.security.AuthenticatedUser;
import com.teampulse.security.Role;
import com.teampulse.tracking.event.ActivityEventRepository;
import com.teampulse.tracking.event.EventService;
import com.teampulse.tracking.outbox.FakeOutboxTransport;
import com.teampulse.tracking.outbox.OutboxCleanup;
import com.teampulse.tracking.outbox.OutboxEntity;
import com.teampulse.tracking.outbox.OutboxPublisher;
import com.teampulse.tracking.outbox.OutboxRepository;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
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
    registry.add("teampulse.events.retry-backoff", () -> "0s");
    registry.add("teampulse.events.max-attempts", () -> "5");
  }

  @Autowired private MockMvc mockMvc;
  @Autowired private ObjectMapper json;
  @Autowired private ActivityEventRepository events;
  @Autowired private OutboxRepository outbox;
  @Autowired private OutboxPublisher publisher;
  @Autowired private OutboxCleanup cleanup;
  @Autowired private EventService eventService;
  @Autowired private FakeOutboxTransport transport;

  @BeforeEach
  void resetTransport() {
    transport.reset();
    for (int i = 0; i < 20; i++) {
      boolean pending =
          outbox.findAll().stream()
              .anyMatch(row -> row.getPublishedAt() == null && row.getFailedAt() == null);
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
    Instant occurred = Instant.now().truncatedTo(ChronoUnit.MILLIS);
    String first = record(user, team, habit, "same-key", "RUN", "1.5", null, occurred);
    String replay =
        mockMvc
            .perform(
                post("/events")
                    .header(HttpHeaders.AUTHORIZATION, bearer(user, team))
                    .header("Idempotency-Key", "same-key")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(body(habit, "RUN", "1.5", null, occurred)))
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
  void repeatedKeyWithADifferentBodyReturnsConflict() throws Exception {
    UUID user = UUID.randomUUID();
    UUID team = UUID.randomUUID();
    UUID habit = UUID.randomUUID();
    Instant occurred = Instant.now().truncatedTo(ChronoUnit.MILLIS);
    record(user, team, habit, "changed", "RUN", "1.5", null, occurred);
    mockMvc
        .perform(
            post("/events")
                .header(HttpHeaders.AUTHORIZATION, bearer(user, team))
                .header("Idempotency-Key", "changed")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body(habit, "RUN", "9", null, occurred)))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.error").value("idempotency_conflict"));
    assertThat(events.countByUserId(user)).isEqualTo(1);
  }

  @Test
  void concurrentSameKeyCreatesOneRow() throws Exception {
    UUID user = UUID.randomUUID();
    UUID team = UUID.randomUUID();
    Instant occurred = Instant.now().truncatedTo(ChronoUnit.MILLIS);
    JsonNode body = json.readTree(body(UUID.randomUUID(), "RUN", "1", null, occurred));
    AuthenticatedUser caller = new AuthenticatedUser(user, Role.EMPLOYEE, team);
    ExecutorService pool = Executors.newFixedThreadPool(2);
    CountDownLatch start = new CountDownLatch(1);
    try {
      Future<EventService.RecordResult> first =
          pool.submit(
              () -> {
                start.await();
                return eventService.record(caller, "race", body);
              });
      Future<EventService.RecordResult> second =
          pool.submit(
              () -> {
                start.await();
                return eventService.record(caller, "race", body);
              });
      start.countDown();
      EventService.RecordResult left = first.get(10, TimeUnit.SECONDS);
      EventService.RecordResult right = second.get(10, TimeUnit.SECONDS);
      assertThat(left.event().id()).isEqualTo(right.event().id());
      assertThat(List.of(left.created(), right.created())).containsExactlyInAnyOrder(true, false);
      assertThat(events.countByUserId(user)).isEqualTo(1);
    } finally {
      pool.shutdownNow();
    }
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
    assertThat(payload.get("activityDate").asText())
        .isEqualTo(
            Instant.parse(payload.get("occurredAt").asText())
                .atZone(java.time.ZoneOffset.UTC)
                .toLocalDate()
                .toString());
    assertThat(validate(payload)).isEmpty();
    ObjectNode withoutDate = payload.deepCopy();
    withoutDate.remove("activityDate");
    assertThat(validate(withoutDate)).isEmpty();

    String withoutChallenge =
        record(user, team, habit, "contract-plain", "RUN", "1", null, Instant.now());
    UUID plainId = UUID.fromString(json.readTree(withoutChallenge).get("id").asText());
    JsonNode plain = json.readTree(outbox.findById(plainId).orElseThrow().getPayloadJson());
    assertThat(plain.has("challengeId")).isFalse();
    assertThat(validate(plain)).isEmpty();
  }

  @Test
  void outboxRowSurvivesACrashAndIsDeliveredAfterRestart() throws Exception {
    UUID user = UUID.randomUUID();
    UUID team = UUID.randomUUID();
    String created = record(user, team, UUID.randomUUID(), "kill", "RUN", "1", null, Instant.now());
    UUID id = UUID.fromString(json.readTree(created).get("id").asText());
    transport.failNext(new IllegalStateException("killed"));
    assertThatThrownBy(() -> publisher.publishPending())
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("killed");
    assertThat(outbox.findById(id).orElseThrow().getPublishedAt()).isNull();
    assertThat(outbox.findById(id).orElseThrow().getAttempts()).isZero();

    publisher.publishPending();
    assertThat(outbox.findById(id).orElseThrow().getPublishedAt()).isNotNull();
    assertThat(transport.attempts()).containsExactly(id);
  }

  @Test
  void failedPutEventsLeavesTheRowUnpublishedUntilTheNextPass() throws Exception {
    UUID user = UUID.randomUUID();
    UUID team = UUID.randomUUID();
    String created =
        record(user, team, UUID.randomUUID(), "throw-batch", "RUN", "1", null, Instant.now());
    UUID id = UUID.fromString(json.readTree(created).get("id").asText());
    transport.failNext(new IllegalStateException("put-events-failed"));
    assertThatThrownBy(() -> publisher.publishPending()).isInstanceOf(IllegalStateException.class);
    assertThat(outbox.findById(id).orElseThrow().getPublishedAt()).isNull();
    publisher.publishPending();
    assertThat(outbox.findById(id).orElseThrow().getPublishedAt()).isNotNull();
  }

  @Test
  void failedEntryCountLeavesThatEntryUnpublishedUntilTheNextPass() throws Exception {
    UUID user = UUID.randomUUID();
    UUID team = UUID.randomUUID();
    UUID habit = UUID.randomUUID();
    String second = record(user, team, habit, "partial-a", "RUN", "1", null, Instant.now());
    String third = record(user, team, habit, "partial-b", "RUN", "1", null, Instant.now());
    UUID secondId = UUID.fromString(json.readTree(second).get("id").asText());
    UUID thirdId = UUID.fromString(json.readTree(third).get("id").asText());
    transport.script(List.of(true, false));
    publisher.publishPending();
    assertThat(outbox.findById(secondId).orElseThrow().getPublishedAt()).isNotNull();
    assertThat(outbox.findById(thirdId).orElseThrow().getPublishedAt()).isNull();
    assertThat(outbox.findById(thirdId).orElseThrow().getAttempts()).isEqualTo(1);
    publisher.publishPending();
    assertThat(outbox.findById(thirdId).orElseThrow().getPublishedAt()).isNotNull();
    assertThat(transport.attempts()).containsExactly(secondId, thirdId, thirdId);
  }

  @Test
  void retriedPublishKeepsTheSameEventId() throws Exception {
    UUID user = UUID.randomUUID();
    UUID team = UUID.randomUUID();
    String created =
        record(user, team, UUID.randomUUID(), "stable", "RUN", "1", null, Instant.now());
    UUID id = UUID.fromString(json.readTree(created).get("id").asText());
    transport.script(List.of(false));
    publisher.publishPending();
    publisher.publishPending();
    assertThat(transport.payloads()).hasSize(2);
    assertThat(json.readTree(transport.payloads().get(0)).get("eventId").asText())
        .isEqualTo(id.toString())
        .isEqualTo(json.readTree(transport.payloads().get(1)).get("eventId").asText());
    assertThat(transport.payloads().get(0)).isEqualTo(transport.payloads().get(1));
  }

  @Test
  void twoPublishersDoNotDoublePublishTheSameRow() throws Exception {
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

  @Test
  @ExtendWith(OutputCaptureExtension.class)
  void poisonRowStopsAfterMaxAttempts(CapturedOutput output) throws Exception {
    UUID user = UUID.randomUUID();
    UUID team = UUID.randomUUID();
    String created =
        record(user, team, UUID.randomUUID(), "poison", "RUN", "1", null, Instant.now());
    UUID id = UUID.fromString(json.readTree(created).get("id").asText());
    for (int attempt = 0; attempt < 5; attempt++) {
      transport.script(List.of(false));
      publisher.publishPending();
    }
    OutboxEntity row = outbox.findById(id).orElseThrow();
    assertThat(row.getPublishedAt()).isNull();
    assertThat(row.getFailedAt()).isNotNull();
    assertThat(row.getAttempts()).isEqualTo(5);
    assertThat(output).contains("OutboxPublishFailed").contains(id.toString());
    int sends = transport.attempts().size();
    publisher.publishPending();
    assertThat(transport.attempts()).hasSize(sends);
  }

  @Test
  void poisonRowDoesNotBlockTheRestOfTheBatch() throws Exception {
    UUID user = UUID.randomUUID();
    UUID team = UUID.randomUUID();
    UUID habit = UUID.randomUUID();
    String bad = record(user, team, habit, "bad", "RUN", "1", null, Instant.now());
    String good = record(user, team, habit, "good", "RUN", "1", null, Instant.now());
    UUID badId = UUID.fromString(json.readTree(bad).get("id").asText());
    UUID goodId = UUID.fromString(json.readTree(good).get("id").asText());
    transport.script(List.of(false, true));
    publisher.publishPending();
    assertThat(outbox.findById(badId).orElseThrow().getPublishedAt()).isNull();
    assertThat(outbox.findById(goodId).orElseThrow().getPublishedAt()).isNotNull();
  }

  @Test
  void publisherSendsAtMostTenEntries() throws Exception {
    UUID user = UUID.randomUUID();
    UUID team = UUID.randomUUID();
    UUID habit = UUID.randomUUID();
    for (int i = 0; i < 11; i++) {
      record(user, team, habit, "batch-" + i, "RUN", "1", null, Instant.now());
    }
    publisher.publishPending();
    assertThat(transport.attempts()).hasSize(10);
    long unpublished =
        outbox.findAll().stream()
            .filter(row -> row.getPublishedAt() == null && row.getFailedAt() == null)
            .count();
    assertThat(unpublished).isEqualTo(1);
  }

  @Test
  void oversizedEntryIsFailedWithoutBlockingTheBatch() throws Exception {
    UUID user = UUID.randomUUID();
    UUID team = UUID.randomUUID();
    String created = record(user, team, UUID.randomUUID(), "fits", "RUN", "1", null, Instant.now());
    UUID goodId = UUID.fromString(json.readTree(created).get("id").asText());
    UUID hugeId = UUID.randomUUID();
    String huge = "x".repeat(OutboxPublisher.ENTRY_MAX_BYTES + 1);
    outbox.save(new OutboxEntity(hugeId, "ActivityCompleted", huge, Instant.EPOCH, null));
    publisher.publishPending();
    assertThat(outbox.findById(hugeId).orElseThrow().getFailedAt()).isNotNull();
    assertThat(outbox.findById(goodId).orElseThrow().getPublishedAt()).isNotNull();
    assertThat(transport.attempts()).containsExactly(goodId);
    assertThat(huge.getBytes(StandardCharsets.UTF_8).length)
        .isGreaterThan(OutboxPublisher.ENTRY_MAX_BYTES);
  }

  @Test
  void cleanupDeletesRowsPublishedMoreThanSevenDaysAgo() {
    Instant now = Instant.now();
    UUID oldId = UUID.randomUUID();
    UUID recentId = UUID.randomUUID();
    UUID pendingId = UUID.randomUUID();
    outbox.save(
        new OutboxEntity(
            oldId,
            "ActivityCompleted",
            "{}",
            now.minus(8, ChronoUnit.DAYS),
            now.minus(8, ChronoUnit.DAYS)));
    outbox.save(
        new OutboxEntity(
            recentId,
            "ActivityCompleted",
            "{}",
            now.minus(1, ChronoUnit.DAYS),
            now.minus(1, ChronoUnit.DAYS)));
    outbox.save(new OutboxEntity(pendingId, "ActivityCompleted", "{}", now, null));
    cleanup.deleteExpired();
    assertThat(outbox.findById(oldId)).isEmpty();
    assertThat(outbox.findById(recentId)).isPresent();
    assertThat(outbox.findById(pendingId)).isPresent();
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
