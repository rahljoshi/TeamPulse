package com.teampulse.challenge;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.teampulse.challenge.badge.BadgeService;
import com.teampulse.challenge.badge.UserBadgeRepository;
import com.teampulse.challenge.challenge.ParticipantEntity;
import com.teampulse.challenge.challenge.ParticipantRepository;
import com.teampulse.challenge.progress.ProcessedEventRepository;
import com.teampulse.challenge.progress.ProgressService;
import java.math.BigDecimal;
import java.security.KeyPair;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.RequestBuilder;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest(properties = "spring.task.scheduling.enabled=false")
@AutoConfigureMockMvc
@ActiveProfiles("dev")
@Testcontainers
class ChallengeIntegrationTest {

  private static final KeyPair KEYS = TestJwt.generate();
  private static final UUID MANAGER = UUID.fromString("00000000-0000-4000-8000-000000000099");
  private static final UUID EMPLOYEE = UUID.fromString("00000000-0000-4000-8000-000000000011");
  private static final UUID TEAM = UUID.fromString("10000000-0000-4000-8000-000000000001");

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
    registry.add("teampulse.challenges.queue-url", () -> "");
  }

  @Autowired private MockMvc mockMvc;
  @Autowired private ObjectMapper json;
  @Autowired private ProgressService progress;
  @Autowired private BadgeService badges;
  @Autowired private UserBadgeRepository userBadges;
  @Autowired private ParticipantRepository participants;
  @Autowired private ProcessedEventRepository processedEvents;

  @Test
  void devProfileSeedsChallengesAndStatusComesFromDates() throws Exception {
    JsonNode active = list("status=ACTIVE");
    assertThat(titles(active)).contains("Winter run");
    JsonNode upcoming = list("status=UPCOMING");
    assertThat(titles(upcoming)).contains("Spring hike");
    JsonNode ended = list("status=ENDED");
    assertThat(titles(ended)).contains("Last year cycle");
    assertThat(list("activityType=RUN").toString()).contains("Winter run");
    assertThat(query("q", "100%").toString()).doesNotContain("Winter run");
    UUID created = create(MANAGER, "MANAGER", TEAM, "Ada", "100% _ready", "RUN", days(-1), days(1));
    assertThat(query("q", "100% _").toString()).contains(created.toString());
    assertThat(list("from=" + days(2) + "&to=" + days(3)).toString())
        .doesNotContain(created.toString());
  }

  @Test
  void employeeCannotCreateAndAUserWithoutATeamCannotJoin() throws Exception {
    mockMvc
        .perform(
            post("/challenges")
                .header("Authorization", bearer(EMPLOYEE, "EMPLOYEE", TEAM, "Ada"))
                .contentType(MediaType.APPLICATION_JSON)
                .content(challengeBody("Nope", "RUN", days(-1), days(1))))
        .andExpect(status().isForbidden());
    mockMvc.perform(get("/challenges")).andExpect(status().isUnauthorized());
    UUID id = create(MANAGER, "MANAGER", TEAM, "Ada", "Open", "WALK", days(-1), days(1));
    mockMvc
        .perform(
            post("/challenges/" + id + "/join")
                .header("Authorization", bearer(EMPLOYEE, "EMPLOYEE", null, "Ada"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
        .andExpect(status().isBadRequest())
        .andExpect(
            result ->
                assertThat(result.getResponse().getContentAsString()).contains("team_required"));
    mockMvc
        .perform(
            post("/challenges/" + id + "/join")
                .header("Authorization", bearer(EMPLOYEE, "EMPLOYEE", TEAM, "Ada"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"userId\":\"" + EMPLOYEE + "\"}"))
        .andExpect(status().isBadRequest());
  }

  @Test
  void duplicateMessageAddsTheScoreOnce() throws Exception {
    UUID id = joinedChallenge();
    String body = progressBody(id, EMPLOYEE, new BigDecimal("2.5"), days(0));
    progress.apply(body);
    progress.apply(body);
    JsonNode board = individual(EMPLOYEE, id);
    assertThat(board).hasSize(1);
    assertThat(new BigDecimal(board.get(0).get("score").asText())).isEqualByComparingTo("2.5");
    assertThat(team(EMPLOYEE, id).get(0).get("score").decimalValue()).isEqualByComparingTo("2.5");
  }

  @Test
  void nonParticipantProgressIsIgnored() throws Exception {
    UUID id = joinedChallenge();
    UUID stranger = UUID.randomUUID();
    progress.apply(progressBody(id, stranger, BigDecimal.ONE, days(0)));
    assertThat(individual(EMPLOYEE, id)).isEmpty();
    assertThat(team(EMPLOYEE, id)).isEmpty();
  }

  @Test
  void outOfWindowActivityDateIsIgnored() throws Exception {
    UUID id = joinedChallenge();
    progress.apply(progressBody(id, EMPLOYEE, BigDecimal.ONE, "2020-01-01"));
    assertThat(individual(EMPLOYEE, id)).isEmpty();
    assertThat(team(EMPLOYEE, id)).isEmpty();
  }

  @Test
  void managerGetsNotFoundOnIndividualLeaderboardOfAChallengeTheyDidNotJoin() throws Exception {
    UUID id = create(MANAGER, "MANAGER", TEAM, "Ada", "Private board", "RUN", days(-1), days(1));
    MvcResult hidden =
        mockMvc
            .perform(
                get("/challenges/" + id + "/leaderboard")
                    .param("scope", "individual")
                    .header("Authorization", bearer(MANAGER, "MANAGER", TEAM, "Ada")))
            .andExpect(status().isNotFound())
            .andReturn();
    MvcResult missing =
        mockMvc
            .perform(
                get("/challenges/" + UUID.randomUUID() + "/leaderboard")
                    .param("scope", "team")
                    .header("Authorization", bearer(MANAGER, "MANAGER", TEAM, "Ada")))
            .andExpect(status().isNotFound())
            .andReturn();
    assertThat(hidden.getResponse().getContentAsString())
        .isEqualTo(missing.getResponse().getContentAsString())
        .isEqualTo("{\"error\":\"not_found\"}");
    mockMvc
        .perform(
            get("/challenges/" + id + "/leaderboard")
                .param("scope", "team")
                .header("Authorization", bearer(MANAGER, "MANAGER", TEAM, "Ada")))
        .andExpect(status().isOk());
  }

  @Test
  void leaderboardHasNoEmailOrUserId() throws Exception {
    UUID id = joinedChallenge();
    progress.apply(progressBody(id, EMPLOYEE, BigDecimal.ONE, days(0)));
    String body = individual(EMPLOYEE, id).toString();
    assertThat(body).contains("Ada Lovelace");
    assertThat(body).doesNotContain("email", "userId", EMPLOYEE.toString(), TEAM.toString());
    assertThat(team(EMPLOYEE, id).toString())
        .doesNotContain("email", "userId", EMPLOYEE.toString());
  }

  @Test
  void concurrentDoubleJoinCreatesOneRow() throws Exception {
    UUID id = create(MANAGER, "MANAGER", TEAM, "Ada", "Race", "RUN", days(-1), days(1));
    ExecutorService pool = Executors.newFixedThreadPool(2);
    CountDownLatch start = new CountDownLatch(1);
    try {
      Future<Integer> first = pool.submit(() -> joinStatus(id, start));
      Future<Integer> second = pool.submit(() -> joinStatus(id, start));
      start.countDown();
      assertThat(first.get()).isIn(200, 201);
      assertThat(second.get()).isIn(200, 201);
    } finally {
      pool.shutdownNow();
    }
    assertThat(
            participants.findAll().stream()
                .map(ParticipantEntity::getChallengeId)
                .filter(id::equals)
                .count())
        .isEqualTo(1);
    mockMvc
        .perform(
            post("/challenges/" + id + "/join")
                .header("Authorization", bearer(EMPLOYEE, "EMPLOYEE", TEAM, "Ada Lovelace"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
        .andExpect(status().isOk());
  }

  @Test
  void everyEndpointRequiresAJwt() throws Exception {
    UUID id = UUID.randomUUID();
    RequestBuilder[] calls = {
      get("/challenges"),
      post("/challenges").contentType(MediaType.APPLICATION_JSON).content("{}"),
      post("/challenges/" + id + "/join").contentType(MediaType.APPLICATION_JSON).content("{}"),
      get("/challenges/" + id + "/leaderboard").param("scope", "team"),
      get("/challenges/" + id + "/leaderboard").param("scope", "individual"),
      get("/badges/me")
    };
    for (RequestBuilder call : calls) {
      mockMvc.perform(call).andExpect(status().isUnauthorized());
    }
    mockMvc
        .perform(get("/challenges").header("Authorization", "Bearer not-a-jwt"))
        .andExpect(status().isUnauthorized());
  }

  @Test
  void mismatchedActivityTypeAddsNoScore() throws Exception {
    UUID id = joinedChallenge();
    progress.apply(progressBody(id, EMPLOYEE, BigDecimal.ONE, days(0), "SWIM", UUID.randomUUID()));
    assertThat(individual(EMPLOYEE, id)).isEmpty();
  }

  @Test
  void dailyCapKeepsTheScoreAtTen() throws Exception {
    UUID id = joinedChallenge();
    progress.apply(
        progressBody(id, EMPLOYEE, new BigDecimal("15"), days(0), "RUN", UUID.randomUUID()));
    progress.apply(progressBody(id, EMPLOYEE, BigDecimal.ONE, days(0), "RUN", UUID.randomUUID()));
    assertThat(new BigDecimal(individual(EMPLOYEE, id).get(0).get("score").asText()))
        .isEqualByComparingTo("10");
  }

  @Test
  void activityBeforeJoinDateAddsNoScore() throws Exception {
    UUID id = create(MANAGER, "MANAGER", TEAM, "Ada", "Late join", "RUN", days(-5), days(2));
    mockMvc
        .perform(
            post("/challenges/" + id + "/join")
                .header("Authorization", bearer(EMPLOYEE, "EMPLOYEE", TEAM, "Ada Lovelace"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
        .andExpect(status().isCreated());
    progress.apply(progressBody(id, EMPLOYEE, BigDecimal.ONE, days(-2), "RUN", UUID.randomUUID()));
    assertThat(individual(EMPLOYEE, id)).isEmpty();
    progress.apply(progressBody(id, EMPLOYEE, BigDecimal.ONE, days(0), "RUN", UUID.randomUUID()));
    assertThat(new BigDecimal(individual(EMPLOYEE, id).get(0).get("score").asText()))
        .isEqualByComparingTo("1");
  }

  @Test
  void awardedBadgeAppearsOnce() throws Exception {
    String body =
        """
        {"detail":{"userId":"%s","badgeCode":"FIRST_ACTIVITY","awardedAt":"2026-12-03T00:00:00Z"}}
        """
            .formatted(EMPLOYEE);
    badges.apply(body);
    badges.apply(body);
    MvcResult result =
        mockMvc
            .perform(
                get("/badges/me")
                    .header("Authorization", bearer(EMPLOYEE, "EMPLOYEE", TEAM, "Ada")))
            .andExpect(status().isOk())
            .andReturn();
    JsonNode rows = json.readTree(result.getResponse().getContentAsString());
    assertThat(rows).hasSize(1);
    assertThat(rows.get(0).get("code").asText()).isEqualTo("FIRST_ACTIVITY");
    assertThat(userBadges.count()).isEqualTo(1);
  }

  @Test
  void malformedProgressIsRejectedAndNotRecorded() {
    long before = processedEvents.count();
    assertThatThrownBy(() -> progress.apply("{\"detail\":{}}"))
        .isInstanceOf(IllegalArgumentException.class);
    assertThat(processedEvents.count()).isEqualTo(before);
  }

  @Test
  void callerWithNoAwardSeesAnEmptyBadgeList() throws Exception {
    UUID other = UUID.randomUUID();
    mockMvc
        .perform(
            get("/badges/me").header("Authorization", bearer(other, "EMPLOYEE", TEAM, "Nobody")))
        .andExpect(status().isOk())
        .andExpect(result -> assertThat(result.getResponse().getContentAsString()).isEqualTo("[]"));
  }

  private int joinStatus(UUID id, CountDownLatch start) throws Exception {
    start.await();
    return mockMvc
        .perform(
            post("/challenges/" + id + "/join")
                .header("Authorization", bearer(EMPLOYEE, "EMPLOYEE", TEAM, "Ada Lovelace"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
        .andReturn()
        .getResponse()
        .getStatus();
  }

  private UUID joinedChallenge() throws Exception {
    UUID id = create(MANAGER, "MANAGER", TEAM, "Ada", "Score", "RUN", days(-1), days(1));
    mockMvc
        .perform(
            post("/challenges/" + id + "/join")
                .header("Authorization", bearer(EMPLOYEE, "EMPLOYEE", TEAM, "Ada Lovelace"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
        .andExpect(status().isCreated());
    return id;
  }

  private UUID create(
      UUID userId,
      String role,
      UUID teamId,
      String name,
      String title,
      String activity,
      String start,
      String end)
      throws Exception {
    MvcResult result =
        mockMvc
            .perform(
                post("/challenges")
                    .header("Authorization", bearer(userId, role, teamId, name))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(challengeBody(title, activity, start, end)))
            .andExpect(status().isCreated())
            .andReturn();
    return UUID.fromString(
        json.readTree(result.getResponse().getContentAsString()).get("id").asText());
  }

  private JsonNode list(String query) throws Exception {
    MvcResult result =
        mockMvc
            .perform(
                get("/challenges?" + query)
                    .header("Authorization", bearer(EMPLOYEE, "EMPLOYEE", TEAM, "Ada")))
            .andExpect(status().isOk())
            .andReturn();
    return json.readTree(result.getResponse().getContentAsString());
  }

  private JsonNode query(String name, String value) throws Exception {
    MvcResult result =
        mockMvc
            .perform(
                get("/challenges")
                    .param(name, value)
                    .header("Authorization", bearer(EMPLOYEE, "EMPLOYEE", TEAM, "Ada")))
            .andExpect(status().isOk())
            .andReturn();
    return json.readTree(result.getResponse().getContentAsString());
  }

  private JsonNode individual(UUID userId, UUID challengeId) throws Exception {
    MvcResult result =
        mockMvc
            .perform(
                get("/challenges/" + challengeId + "/leaderboard")
                    .param("scope", "individual")
                    .header("Authorization", bearer(userId, "EMPLOYEE", TEAM, "Ada Lovelace")))
            .andExpect(status().isOk())
            .andReturn();
    return json.readTree(result.getResponse().getContentAsString());
  }

  private JsonNode team(UUID userId, UUID challengeId) throws Exception {
    MvcResult result =
        mockMvc
            .perform(
                get("/challenges/" + challengeId + "/leaderboard")
                    .param("scope", "team")
                    .header("Authorization", bearer(userId, "EMPLOYEE", TEAM, "Ada Lovelace")))
            .andExpect(status().isOk())
            .andReturn();
    return json.readTree(result.getResponse().getContentAsString());
  }

  private static String progressBody(
      UUID challengeId, UUID userId, BigDecimal delta, String activityDate) {
    return """
        {"detail":{"challengeId":"%s","userId":"%s","teamId":"%s","deltaScore":%s,"sourceEventId":"%s","activityDate":"%s","activityType":"%s"}}
        """
        .formatted(
            challengeId,
            userId,
            TEAM,
            delta.toPlainString(),
            UUID.nameUUIDFromBytes((challengeId + userId.toString() + activityDate).getBytes()),
            activityDate,
            "RUN");
  }

  private static String progressBody(
      UUID challengeId,
      UUID userId,
      BigDecimal delta,
      String activityDate,
      String activityType,
      UUID sourceEventId) {
    return """
        {"detail":{"challengeId":"%s","userId":"%s","teamId":"%s","deltaScore":%s,"sourceEventId":"%s","activityDate":"%s","activityType":"%s"}}
        """
        .formatted(
            challengeId,
            userId,
            TEAM,
            delta.toPlainString(),
            sourceEventId,
            activityDate,
            activityType);
  }

  private static String challengeBody(String title, String activity, String start, String end) {
    return """
        {"title":"%s","activityType":"%s","startDate":"%s","endDate":"%s"}
        """
        .formatted(title, activity, start, end);
  }

  private static String bearer(UUID userId, String role, UUID teamId, String name) {
    return "Bearer " + TestJwt.token(KEYS, userId, role, teamId, name);
  }

  private static String days(int offset) {
    return LocalDate.now(ZoneOffset.UTC).plusDays(offset).toString();
  }

  private static java.util.List<String> titles(JsonNode rows) {
    java.util.List<String> titles = new java.util.ArrayList<>();
    rows.forEach(row -> titles.add(row.get("title").asText()));
    return titles;
  }
}
