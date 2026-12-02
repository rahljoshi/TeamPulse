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

    for (Caller caller :
        new Caller[] {
          new Caller(SeedIds.ALPHA2, "EMPLOYEE", SeedIds.TEAM_ALPHA),
          new Caller(SeedIds.MANAGER_ALPHA, "MANAGER", SeedIds.TEAM_ALPHA),
          new Caller(SeedIds.ADMIN, "ADMIN", null)
        }) {
      mockMvc
          .perform(
              patch("/habits/" + SeedIds.MORNING_RUN)
                  .header(HttpHeaders.AUTHORIZATION, bearer(caller))
                  .contentType(MediaType.APPLICATION_JSON)
                  .content("{\"title\":\"Stolen\"}"))
          .andExpect(status().isForbidden())
          .andExpect(jsonPath("$.error").value("forbidden"))
          .andExpect(jsonPath("$.title").doesNotExist());
      mockMvc
          .perform(
              delete("/habits/" + SeedIds.MORNING_RUN)
                  .header(HttpHeaders.AUTHORIZATION, bearer(caller)))
          .andExpect(status().isForbidden())
          .andExpect(jsonPath("$.error").value("forbidden"))
          .andExpect(jsonPath("$.title").doesNotExist());
    }

    mockMvc
        .perform(
            delete("/habits/" + SeedIds.SECRET_JOURNAL)
                .header(
                    HttpHeaders.AUTHORIZATION,
                    bearer(SeedIds.ALPHA1, "EMPLOYEE", SeedIds.TEAM_ALPHA)))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.title").doesNotExist());

    mockMvc
        .perform(
            delete("/habits/" + UUID.randomUUID())
                .header(
                    HttpHeaders.AUTHORIZATION,
                    bearer(SeedIds.ALPHA1, "EMPLOYEE", SeedIds.TEAM_ALPHA)))
        .andExpect(status().isNotFound());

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

  private static String bearer(UUID userId, String role, UUID teamId) {
    return "Bearer " + token(userId, role, teamId);
  }

  private static String bearer(Caller caller) {
    return bearer(caller.userId, caller.role, caller.teamId);
  }

  private static String token(UUID userId, String role, UUID teamId) {
    return TestJwt.token(KEYS, userId, role, teamId);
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
