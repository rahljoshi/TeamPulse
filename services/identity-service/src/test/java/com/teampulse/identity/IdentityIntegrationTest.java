package com.teampulse.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nimbusds.jose.crypto.RSASSAVerifier;
import com.nimbusds.jwt.SignedJWT;
import com.teampulse.identity.config.JwtKeyMaterial;
import com.teampulse.identity.seed.SeedCatalog;
import com.teampulse.identity.seed.SeedCredentials;
import com.teampulse.identity.team.TeamRepository;
import com.teampulse.identity.user.UserRepository;
import com.teampulse.security.Role;
import jakarta.servlet.http.Cookie;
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
class IdentityIntegrationTest {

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
    registry.add(
        "teampulse.security.private-key-location", () -> DevPrivateKey.path().toUri().toString());
  }

  @Autowired private MockMvc mockMvc;
  @Autowired private ObjectMapper json;
  @Autowired private UserRepository users;
  @Autowired private TeamRepository teams;

  @Test
  void seedCoversTwoLargeTeamsAndOneTinyTeam() {
    assertThat(users.findAll()).filteredOn(user -> user.getRole() == Role.ADMIN).hasSize(1);
    assertThat(users.findAll()).filteredOn(user -> user.getRole() == Role.MANAGER).hasSize(2);
    assertThat(users.findAll()).filteredOn(user -> user.getRole() == Role.EMPLOYEE).hasSize(15);
    assertThat(users.findAll())
        .filteredOn(
            user ->
                SeedCatalog.TEAM_ALPHA.equals(user.getTeamId()) && user.getRole() == Role.EMPLOYEE)
        .hasSize(6);
    assertThat(users.findAll())
        .filteredOn(
            user ->
                SeedCatalog.TEAM_BETA.equals(user.getTeamId()) && user.getRole() == Role.EMPLOYEE)
        .hasSize(6);
    assertThat(users.findAll())
        .filteredOn(user -> SeedCatalog.TEAM_TINY.equals(user.getTeamId()))
        .hasSize(3);
    assertThat(teams.findById(SeedCatalog.TEAM_TINY))
        .get()
        .extracting(team -> team.getManagerId())
        .isNull();
    assertThat(teams.findById(SeedCatalog.TEAM_ALPHA).orElseThrow().getManagerId())
        .isEqualTo(SeedCatalog.userId(2));
  }

  @Test
  void loginThenMeWithBearerAndCookie() throws Exception {
    MvcResult login =
        mockMvc
            .perform(
                post("/auth/login")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(loginBody(SeedCatalog.ALPHA_EMPLOYEE_EMAIL)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.token").isNotEmpty())
            .andExpect(jsonPath("$.user.role").value("EMPLOYEE"))
            .andExpect(jsonPath("$.user.email").value(SeedCatalog.ALPHA_EMPLOYEE_EMAIL))
            .andExpect(header().exists(HttpHeaders.SET_COOKIE))
            .andReturn();

    String setCookie = login.getResponse().getHeader(HttpHeaders.SET_COOKIE);
    assertSessionCookie(setCookie, false);
    String token = json.readTree(login.getResponse().getContentAsString()).get("token").asText();
    SignedJWT jwt = SignedJWT.parse(token);
    assertThat(jwt.verify(new RSASSAVerifier(devKey().publicKey()))).isTrue();
    assertThat(jwt.getJWTClaimsSet().getSubject()).isEqualTo(SeedCatalog.userId(11).toString());
    assertThat(jwt.getJWTClaimsSet().getStringClaim("role")).isEqualTo("EMPLOYEE");
    assertThat(jwt.getJWTClaimsSet().getStringClaim("teamId"))
        .isEqualTo(SeedCatalog.TEAM_ALPHA.toString());
    assertThat(jwt.getJWTClaimsSet().getStringClaim("name")).isEqualTo("Alpha 1");

    mockMvc
        .perform(get("/auth/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.email").value(SeedCatalog.ALPHA_EMPLOYEE_EMAIL))
        .andExpect(jsonPath("$.passwordHash").doesNotExist());

    mockMvc
        .perform(get("/auth/me").cookie(new Cookie("tp_access", cookieValue(setCookie))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.displayName").value("Alpha 1"));
  }

  @Test
  void badCredentialsAndMissingTokenAreUnauthorized() throws Exception {
    mockMvc
        .perform(
            post("/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"email\":\""
                        + SeedCatalog.ALPHA_EMPLOYEE_EMAIL
                        + "\",\"password\":\"wrong-password\"}"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.error").value("bad_credentials"));

    mockMvc
        .perform(get("/auth/me"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.error").value("unauthorized"));

    mockMvc
        .perform(
            post("/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"alpha1@teampulse.local\"}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error").value("validation"));
  }

  @Test
  void employeeAndManagerCannotUseAdminEndpoints() throws Exception {
    String employee = tokenFor(SeedCatalog.ALPHA_EMPLOYEE_EMAIL);
    String manager = tokenFor(SeedCatalog.MANAGER_ALPHA_EMAIL);
    for (String path : new String[] {"/admin/users", "/admin/teams"}) {
      mockMvc
          .perform(get(path).header(HttpHeaders.AUTHORIZATION, "Bearer " + employee))
          .andExpect(status().isForbidden())
          .andExpect(jsonPath("$.error").value("forbidden"));
      mockMvc
          .perform(
              post(path)
                  .header(HttpHeaders.AUTHORIZATION, "Bearer " + employee)
                  .contentType(MediaType.APPLICATION_JSON)
                  .content("{}"))
          .andExpect(status().isForbidden());
    }
    mockMvc
        .perform(get("/admin/users").header(HttpHeaders.AUTHORIZATION, "Bearer " + manager))
        .andExpect(status().isForbidden());
    mockMvc.perform(get("/admin/users")).andExpect(status().isUnauthorized());
  }

  @Test
  void adminManagesUsersAndTeams() throws Exception {
    String admin = tokenFor(SeedCatalog.ADMIN_EMAIL);
    mockMvc
        .perform(get("/auth/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + admin))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.role").value("ADMIN"))
        .andExpect(jsonPath("$.teamId").doesNotExist());

    MvcResult listed =
        mockMvc
            .perform(get("/admin/users").header(HttpHeaders.AUTHORIZATION, "Bearer " + admin))
            .andExpect(status().isOk())
            .andReturn();
    assertThat(listed.getResponse().getContentAsString()).doesNotContain("passwordHash");
    assertThat(json.readTree(listed.getResponse().getContentAsString())).hasSize(18);

    mockMvc
        .perform(get("/admin/teams").header(HttpHeaders.AUTHORIZATION, "Bearer " + admin))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.length()").value(3));

    mockMvc
        .perform(
            post("/admin/users")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + admin)
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"email\":\"new.employee@teampulse.local\",\"password\":\""
                        + SeedCredentials.PASSWORD
                        + "\",\"displayName\":\"New Employee\",\"role\":\"EMPLOYEE\"}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error").value("team_required"));

    mockMvc
        .perform(
            post("/admin/users")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + admin)
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"email\":\"new.employee@teampulse.local\",\"password\":\""
                        + SeedCredentials.PASSWORD
                        + "\",\"displayName\":\"New Employee\",\"role\":\"EMPLOYEE\",\"teamId\":\""
                        + UUID.randomUUID()
                        + "\"}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error").value("unknown_team"));

    mockMvc
        .perform(
            post("/admin/users")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + admin)
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"email\":\"new.employee@teampulse.local\",\"password\":\""
                        + SeedCredentials.PASSWORD
                        + "\",\"displayName\":\"New Employee\",\"role\":\"EMPLOYEE\",\"teamId\":\""
                        + SeedCatalog.TEAM_ALPHA
                        + "\"}"))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.role").value("EMPLOYEE"))
        .andExpect(jsonPath("$.passwordHash").doesNotExist());

    mockMvc
        .perform(
            post("/admin/teams")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + admin)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Gamma\"}"))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.name").value("Gamma"))
        .andExpect(jsonPath("$.managerId").doesNotExist());

    mockMvc
        .perform(get("/.well-known/jwks.json"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.keys[0].kid").value("teampulse-1"));

    mockMvc
        .perform(
            post("/admin/users")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + admin)
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"email\":\"extra.manager@teampulse.local\",\"password\":\""
                        + SeedCredentials.PASSWORD
                        + "\",\"displayName\":\"Extra Manager\",\"role\":\"MANAGER\",\"teamId\":\""
                        + SeedCatalog.TEAM_ALPHA
                        + "\"}"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.error").value("manager_taken"));

    mockMvc
        .perform(
            post("/admin/teams")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + admin)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Taken\",\"managerId\":\"" + SeedCatalog.userId(2) + "\"}"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.error").value("manager_has_team"));

    mockMvc
        .perform(
            post("/admin/teams")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + admin)
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"name\":\"Employee Lead\",\"managerId\":\""
                        + SeedCatalog.userId(11)
                        + "\"}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error").value("manager_role"));

    MvcResult gamma =
        mockMvc
            .perform(
                post("/admin/teams")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + admin)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"name\":\"Gamma\"}"))
            .andExpect(status().isCreated())
            .andReturn();
    String gammaId = json.readTree(gamma.getResponse().getContentAsString()).get("id").asText();

    MvcResult manager =
        mockMvc
            .perform(
                post("/admin/users")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + admin)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        "{\"email\":\"gamma.manager@teampulse.local\",\"password\":\""
                            + SeedCredentials.PASSWORD
                            + "\",\"displayName\":\"Gamma Manager\",\"role\":\"MANAGER\",\"teamId\":\""
                            + gammaId
                            + "\"}"))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.teamId").value(gammaId))
            .andReturn();
    String managerId = json.readTree(manager.getResponse().getContentAsString()).get("id").asText();

    MvcResult teams =
        mockMvc
            .perform(get("/admin/teams").header(HttpHeaders.AUTHORIZATION, "Bearer " + admin))
            .andExpect(status().isOk())
            .andReturn();
    String listedManager = null;
    for (JsonNode team : json.readTree(teams.getResponse().getContentAsString())) {
      if (gammaId.equals(team.get("id").asText())) {
        listedManager = team.get("managerId").asText();
      }
    }
    assertThat(listedManager).isEqualTo(managerId);

    mockMvc
        .perform(post("/auth/logout"))
        .andExpect(status().isNoContent())
        .andExpect(
            header()
                .string(
                    HttpHeaders.SET_COOKIE,
                    org.hamcrest.Matchers.allOf(
                        org.hamcrest.Matchers.containsString("Max-Age=0"),
                        org.hamcrest.Matchers.containsString("HttpOnly"),
                        org.hamcrest.Matchers.containsString("Secure"),
                        org.hamcrest.Matchers.containsString("SameSite=Lax"))));
  }

  private String tokenFor(String email) throws Exception {
    MvcResult result =
        mockMvc
            .perform(
                post("/auth/login")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(loginBody(email)))
            .andExpect(status().isOk())
            .andReturn();
    JsonNode body = json.readTree(result.getResponse().getContentAsString());
    return body.get("token").asText();
  }

  private static String loginBody(String email) {
    return "{\"email\":\"" + email + "\",\"password\":\"" + SeedCredentials.PASSWORD + "\"}";
  }

  private static String cookieValue(String setCookie) {
    int equals = setCookie.indexOf('=');
    int semi = setCookie.indexOf(';');
    return setCookie.substring(equals + 1, semi);
  }

  private static void assertSessionCookie(String setCookie, boolean cleared) {
    assertThat(setCookie).contains("tp_access=", "HttpOnly", "Secure", "SameSite=Lax");
    if (cleared) {
      assertThat(setCookie).contains("Max-Age=0");
    }
  }

  private static JwtKeyMaterial devKey() {
    return JwtKeyMaterial.fromPrivatePem(DevPrivateKey.pem());
  }
}
