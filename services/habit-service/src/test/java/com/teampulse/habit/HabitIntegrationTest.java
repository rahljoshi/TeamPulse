package com.teampulse.habit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.teampulse.habit.habit.HabitRepository;
import com.teampulse.habit.seed.SeedIds;
import jakarta.persistence.EntityManager;
import jakarta.servlet.http.Cookie;
import java.security.KeyPair;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("dev")
@Transactional
@Testcontainers
class HabitIntegrationTest {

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
  }

  @Autowired private MockMvc mockMvc;
  @Autowired private ObjectMapper json;
  @Autowired private HabitRepository habits;
  @Autowired private EntityManager entityManager;

  @Test
  void privateHabitsStayHiddenFromManagersEmployeesAndAdmins() throws Exception {
    long before = habits.count();
    JsonNode employee = list(SeedIds.ALPHA1, "EMPLOYEE", SeedIds.TEAM_ALPHA);
    assertThat(habits.count()).isEqualTo(before);
    assertThat(titles(employee))
        .containsExactly("Old cycle", "Morning run", "Team stretch", "Alpha walk");
    assertThat(employee.toString()).doesNotContain("Secret journal", "Manager notes", "Beta hike");
    JsonNode walk = byTitle(employee, "Alpha walk");
    assertThat(walk.has("ownerId")).isFalse();
    assertThat(walk.has("activityType")).isFalse();
    assertThat(walk.has("targetPerWeek")).isFalse();
    assertThat(walk.has("createdAt")).isFalse();
    assertThat(walk.has("archived")).isFalse();
    assertThat(walk.get("visibility").asText()).isEqualTo("TEAM");
    JsonNode own = byTitle(employee, "Morning run");
    assertThat(own.get("ownerId").asText()).isEqualTo(SeedIds.ALPHA1.toString());
    assertThat(own.get("activityType").asText()).isEqualTo("RUN");

    JsonNode manager = list(SeedIds.MANAGER_ALPHA, "MANAGER", SeedIds.TEAM_ALPHA);
    assertThat(titles(manager)).contains("Manager notes", "Team stretch", "Alpha walk");
    assertThat(manager.toString())
        .doesNotContain("Morning run", "Secret journal", "Old cycle", "Beta hike");

    JsonNode admin = list(SeedIds.ADMIN, "ADMIN", null);
    assertThat(admin).isEmpty();

    mockMvc
        .perform(
            get("/habits")
                .cookie(
                    new Cookie("tp_access", token(SeedIds.ALPHA1, "EMPLOYEE", SeedIds.TEAM_ALPHA))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[?(@.title == 'Morning run')]").exists());
  }

  @Test
  void filtersSelectActivityStatusDatesAndTitle() throws Exception {
    assertThat(
            titles(
                list("/habits?activityType=run", SeedIds.ALPHA1, "EMPLOYEE", SeedIds.TEAM_ALPHA)))
        .containsExactly("Morning run");
    assertThat(titles(list("/habits?q=stretch", SeedIds.ALPHA1, "EMPLOYEE", SeedIds.TEAM_ALPHA)))
        .containsExactly("Team stretch");
    assertThat(
            titles(list("/habits?status=archived", SeedIds.ALPHA1, "EMPLOYEE", SeedIds.TEAM_ALPHA)))
        .containsExactly("Old cycle");
    assertThat(
            titles(
                list(
                    "/habits?from=2026-02-01&to=2026-03-31",
                    SeedIds.ALPHA1,
                    "EMPLOYEE",
                    SeedIds.TEAM_ALPHA)))
        .containsExactly("Team stretch", "Alpha walk");
    mockMvc
        .perform(
            get("/habits?status=nope")
                .header(
                    HttpHeaders.AUTHORIZATION,
                    bearer(SeedIds.ALPHA1, "EMPLOYEE", SeedIds.TEAM_ALPHA)))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error").value("invalid_status"));
  }

  @Test
  void ownerCanCreateUpdateAndDelete() throws Exception {
    MvcResult created =
        mockMvc
            .perform(
                post("/habits")
                    .header(
                        HttpHeaders.AUTHORIZATION,
                        bearer(SeedIds.ALPHA1, "EMPLOYEE", SeedIds.TEAM_ALPHA))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        "{\"title\":\"Evening read\",\"activityType\":\"READ\",\"visibility\":\"PRIVATE\",\"targetPerWeek\":2}"))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.ownerId").value(SeedIds.ALPHA1.toString()))
            .andExpect(jsonPath("$.archived").value(false))
            .andReturn();
    String id = json.readTree(created.getResponse().getContentAsString()).get("id").asText();

    mockMvc
        .perform(
            patch("/habits/" + id)
                .header(
                    HttpHeaders.AUTHORIZATION,
                    bearer(SeedIds.ALPHA1, "EMPLOYEE", SeedIds.TEAM_ALPHA))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\":\"Evening pages\",\"archived\":true}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.title").value("Evening pages"))
        .andExpect(jsonPath("$.archived").value(true));

    mockMvc
        .perform(
            delete("/habits/" + id)
                .header(
                    HttpHeaders.AUTHORIZATION,
                    bearer(SeedIds.ALPHA1, "EMPLOYEE", SeedIds.TEAM_ALPHA)))
        .andExpect(status().isNoContent());
  }

  @Test
  void writesRejectAnonymousAndNonOwners() throws Exception {
    mockMvc
        .perform(
            post("/habits")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"title\":\"Nope\",\"activityType\":\"RUN\",\"visibility\":\"PRIVATE\",\"targetPerWeek\":1}"))
        .andExpect(status().isUnauthorized());
    mockMvc
        .perform(
            patch("/habits/" + SeedIds.MORNING_RUN)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\":\"Stolen\"}"))
        .andExpect(status().isUnauthorized());
    mockMvc.perform(delete("/habits/" + SeedIds.MORNING_RUN)).andExpect(status().isUnauthorized());

    mockMvc
        .perform(
            delete("/habits/" + UUID.randomUUID())
                .header(
                    HttpHeaders.AUTHORIZATION,
                    bearer(SeedIds.ALPHA1, "EMPLOYEE", SeedIds.TEAM_ALPHA)))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.error").value("not_found"));

    mockMvc
        .perform(
            post("/habits")
                .header(HttpHeaders.AUTHORIZATION, bearer(SeedIds.ADMIN, "ADMIN", null))
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"title\":\"Admin team\",\"activityType\":\"RUN\",\"visibility\":\"TEAM\",\"targetPerWeek\":1}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error").value("team_required"));
  }

  @Test
  void managerListDoesNotShowEmployeePrivateHabit() throws Exception {
    JsonNode manager = list(SeedIds.MANAGER_ALPHA, "MANAGER", SeedIds.TEAM_ALPHA);
    assertThat(titles(manager)).doesNotContain("Morning run", "Secret journal", "Old cycle");
    assertThat(manager.toString())
        .doesNotContain(SeedIds.ALPHA1.toString(), SeedIds.ALPHA2.toString());
  }

  @Test
  void adminListDoesNotShowEmployeePrivateHabit() throws Exception {
    JsonNode admin = list(SeedIds.ADMIN, "ADMIN", null);
    assertThat(admin).isEmpty();
    assertThat(admin.toString()).doesNotContain("Morning run", "Secret journal");
  }

  @Test
  void teammateListDoesNotShowEmployeePrivateHabit() throws Exception {
    JsonNode teammate = list(SeedIds.ALPHA1, "EMPLOYEE", SeedIds.TEAM_ALPHA);
    assertThat(titles(teammate)).doesNotContain("Secret journal", "Manager notes");
    assertThat(teammate.toString()).doesNotContain(SeedIds.ALPHA2.toString());
  }

  @Test
  void hiddenPrivateHabitByIdIsNotFoundForEmployeeManagerAndAdmin() throws Exception {
    UUID missing = UUID.randomUUID();
    for (Caller caller :
        new Caller[] {
          new Caller(SeedIds.ALPHA1, "EMPLOYEE", SeedIds.TEAM_ALPHA),
          new Caller(SeedIds.MANAGER_ALPHA, "MANAGER", SeedIds.TEAM_ALPHA),
          new Caller(SeedIds.ADMIN, "ADMIN", null)
        }) {
      assertSameNotFound(getById(SeedIds.SECRET_JOURNAL, caller), getById(missing, caller));
      assertSameNotFound(patchById(SeedIds.SECRET_JOURNAL, caller), patchById(missing, caller));
      assertSameNotFound(deleteById(SeedIds.SECRET_JOURNAL, caller), deleteById(missing, caller));
      assertSameNotFound(getById(SeedIds.BETA_HIKE, caller), getById(missing, caller));
    }
    assertThat(habits.findById(SeedIds.SECRET_JOURNAL)).isPresent();
    assertThat(habits.findById(SeedIds.SECRET_JOURNAL).orElseThrow().getTitle())
        .isEqualTo("Secret journal");
  }

  @Test
  void sameTeamHabitIsReadableButNotWritable() throws Exception {
    mockMvc
        .perform(
            get("/habits/" + SeedIds.ALPHA_WALK)
                .header(
                    HttpHeaders.AUTHORIZATION,
                    bearer(SeedIds.ALPHA1, "EMPLOYEE", SeedIds.TEAM_ALPHA)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.title").value("Alpha walk"))
        .andExpect(jsonPath("$.visibility").value("TEAM"))
        .andExpect(jsonPath("$.ownerId").doesNotExist())
        .andExpect(jsonPath("$.ownerName").doesNotExist())
        .andExpect(jsonPath("$.email").doesNotExist())
        .andExpect(jsonPath("$.displayName").doesNotExist());

    mockMvc
        .perform(
            patch("/habits/" + SeedIds.ALPHA_WALK)
                .header(
                    HttpHeaders.AUTHORIZATION,
                    bearer(SeedIds.ALPHA1, "EMPLOYEE", SeedIds.TEAM_ALPHA))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\":\"Stolen\"}"))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.error").value("forbidden"))
        .andExpect(jsonPath("$.title").doesNotExist());
    mockMvc
        .perform(
            delete("/habits/" + SeedIds.ALPHA_WALK)
                .header(
                    HttpHeaders.AUTHORIZATION,
                    bearer(SeedIds.MANAGER_ALPHA, "MANAGER", SeedIds.TEAM_ALPHA)))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.error").value("forbidden"));
    assertThat(habits.findById(SeedIds.ALPHA_WALK).orElseThrow().getTitle())
        .isEqualTo("Alpha walk");
  }

  @Test
  void teamHabitForNonOwnerOmitsOwnerIdentity() throws Exception {
    MvcResult result =
        mockMvc
            .perform(
                get("/habits/" + SeedIds.ALPHA_WALK)
                    .header(
                        HttpHeaders.AUTHORIZATION,
                        bearer(SeedIds.MANAGER_ALPHA, "MANAGER", SeedIds.TEAM_ALPHA)))
            .andExpect(status().isOk())
            .andReturn();
    String body = result.getResponse().getContentAsString();
    JsonNode habit = json.readTree(body);
    assertThat(habit.get("title").asText()).isEqualTo("Alpha walk");
    assertThat(habit.has("ownerId")).isFalse();
    assertThat(habit.has("ownerName")).isFalse();
    assertThat(habit.has("email")).isFalse();
    assertThat(habit.has("displayName")).isFalse();
    assertThat(body).doesNotContain(SeedIds.ALPHA2.toString());
  }

  @Test
  void privateHabitMatchingQueryStaysHidden() throws Exception {
    for (Caller caller :
        new Caller[] {
          new Caller(SeedIds.ALPHA1, "EMPLOYEE", SeedIds.TEAM_ALPHA),
          new Caller(SeedIds.MANAGER_ALPHA, "MANAGER", SeedIds.TEAM_ALPHA),
          new Caller(SeedIds.ADMIN, "ADMIN", null)
        }) {
      JsonNode rows = list("/habits?q=journal", caller.userId, caller.role, caller.teamId);
      assertThat(titles(rows)).doesNotContain("Secret journal");
      assertThat(rows.toString()).doesNotContain(SeedIds.ALPHA2.toString());
    }
    assertThat(titles(list("/habits?q=journal", SeedIds.ALPHA2, "EMPLOYEE", SeedIds.TEAM_ALPHA)))
        .containsExactly("Secret journal");
  }

  @Test
  void queryWildcardsAreLiteralsInsideTheVisibleSet() throws Exception {
    mockMvc
        .perform(
            post("/habits")
                .header(
                    HttpHeaders.AUTHORIZATION,
                    bearer(SeedIds.ALPHA1, "EMPLOYEE", SeedIds.TEAM_ALPHA))
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"title\":\"Save 100%_done\",\"activityType\":\"READ\",\"visibility\":\"PRIVATE\",\"targetPerWeek\":1}"))
        .andExpect(status().isCreated());
    entityManager.flush();

    assertThat(titles(search("100%_done", SeedIds.ALPHA1, "EMPLOYEE", SeedIds.TEAM_ALPHA)))
        .containsExactly("Save 100%_done");
    assertThat(titles(search("%", SeedIds.ALPHA1, "EMPLOYEE", SeedIds.TEAM_ALPHA)))
        .containsExactly("Save 100%_done");
    assertThat(titles(search("_", SeedIds.ALPHA1, "EMPLOYEE", SeedIds.TEAM_ALPHA)))
        .containsExactly("Save 100%_done");
    assertThat(titles(search("\\", SeedIds.ALPHA1, "EMPLOYEE", SeedIds.TEAM_ALPHA))).isEmpty();
    assertThat(titles(search("%", SeedIds.ALPHA2, "EMPLOYEE", SeedIds.TEAM_ALPHA))).isEmpty();
    assertThat(search("%", SeedIds.ALPHA2, "EMPLOYEE", SeedIds.TEAM_ALPHA).toString())
        .doesNotContain("Secret journal", "Morning run");
  }

  @Test
  void pageAndSortDoNotRevealHiddenHabits() throws Exception {
    JsonNode plain = list(SeedIds.ALPHA1, "EMPLOYEE", SeedIds.TEAM_ALPHA);
    JsonNode paged =
        list(
            "/habits?page=2&size=1&sort=title,desc",
            SeedIds.ALPHA1,
            "EMPLOYEE",
            SeedIds.TEAM_ALPHA);
    assertThat(paged).isEqualTo(plain);
    assertThat(paged.isArray()).isTrue();
    assertThat(paged.toString())
        .doesNotContain("total", "hasMore", "Secret journal", "Manager notes");
  }

  private JsonNode list(UUID userId, String role, UUID teamId) throws Exception {
    return list("/habits", userId, role, teamId);
  }

  private JsonNode list(String path, UUID userId, String role, UUID teamId) throws Exception {
    MvcResult result =
        mockMvc
            .perform(get(path).header(HttpHeaders.AUTHORIZATION, bearer(userId, role, teamId)))
            .andExpect(status().isOk())
            .andReturn();
    return json.readTree(result.getResponse().getContentAsString());
  }

  private JsonNode search(String q, UUID userId, String role, UUID teamId) throws Exception {
    MvcResult result =
        mockMvc
            .perform(
                get("/habits")
                    .param("q", q)
                    .header(HttpHeaders.AUTHORIZATION, bearer(userId, role, teamId)))
            .andExpect(status().isOk())
            .andReturn();
    return json.readTree(result.getResponse().getContentAsString());
  }

  private static String bearer(UUID userId, String role, UUID teamId) {
    return "Bearer " + token(userId, role, teamId);
  }

  private static String bearer(Caller caller) {
    return bearer(caller.userId, caller.role, caller.teamId);
  }

  private static String token(UUID userId, String role, UUID teamId) {
    return TestJwt.token(KEYS, userId, role, teamId);
  }

  private ResultActions getById(UUID id, Caller caller) throws Exception {
    return mockMvc.perform(get("/habits/" + id).header(HttpHeaders.AUTHORIZATION, bearer(caller)));
  }

  private ResultActions patchById(UUID id, Caller caller) throws Exception {
    return mockMvc.perform(
        patch("/habits/" + id)
            .header(HttpHeaders.AUTHORIZATION, bearer(caller))
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"title\":\"Stolen\"}"));
  }

  private ResultActions deleteById(UUID id, Caller caller) throws Exception {
    return mockMvc.perform(
        delete("/habits/" + id).header(HttpHeaders.AUTHORIZATION, bearer(caller)));
  }

  private static void assertSameNotFound(ResultActions hidden, ResultActions missing)
      throws Exception {
    MvcResult hiddenResult = hidden.andExpect(status().isNotFound()).andReturn();
    MvcResult missingResult = missing.andExpect(status().isNotFound()).andReturn();
    assertThat(hiddenResult.getResponse().getContentAsString())
        .isEqualTo(missingResult.getResponse().getContentAsString())
        .isEqualTo("{\"error\":\"not_found\"}");
  }

  private static JsonNode byTitle(JsonNode rows, String title) {
    for (JsonNode row : rows) {
      if (title.equals(row.get("title").asText())) {
        return row;
      }
    }
    throw new AssertionError("missing " + title);
  }

  private static java.util.List<String> titles(JsonNode rows) {
    java.util.List<String> titles = new java.util.ArrayList<>();
    for (JsonNode row : rows) {
      titles.add(row.get("title").asText());
    }
    return titles;
  }

  private record Caller(UUID userId, String role, UUID teamId) {}
}
