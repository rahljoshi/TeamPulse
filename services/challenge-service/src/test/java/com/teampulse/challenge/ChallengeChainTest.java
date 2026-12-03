package com.teampulse.challenge;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.SdkBytes;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.eventbridge.EventBridgeClient;
import software.amazon.awssdk.services.eventbridge.model.PutEventsRequestEntry;
import software.amazon.awssdk.services.lambda.LambdaClient;
import software.amazon.awssdk.services.lambda.model.FunctionConfiguration;
import software.amazon.awssdk.services.sqs.SqsClient;

@SpringBootTest(
    properties = {"spring.task.scheduling.enabled=true", "teampulse.challenges.poll-ms=500"})
@AutoConfigureMockMvc
@ActiveProfiles("dev")
@Testcontainers
@EnabledIf("localStackUp")
class ChallengeChainTest {

  private static final KeyPair KEYS = TestJwt.generate();
  private static final URI LOCALSTACK = URI.create("http://localhost:4566");
  private static final UUID USER = UUID.fromString("00000000-0000-4000-8000-000000000021");
  private static final UUID TEAM = UUID.fromString("10000000-0000-4000-8000-000000000001");

  @Container
  static final PostgreSQLContainer<?> POSTGRES =
      new PostgreSQLContainer<>("postgres:16-alpine")
          .withUsername("teampulse")
          .withDatabaseName("teampulse");

  @DynamicPropertySource
  static void datasource(DynamicPropertyRegistry registry) throws Exception {
    registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
    registry.add("spring.datasource.username", POSTGRES::getUsername);
    registry.add("spring.datasource.password", POSTGRES::getPassword);
    registry.add("teampulse.security.public-key-pem", () -> TestJwt.publicPem(KEYS));
    registry.add("teampulse.challenges.endpoint", () -> LOCALSTACK.toString());
    registry.add("teampulse.challenges.queue-url", ChallengeChainTest::queueUrl);
  }

  @Autowired private MockMvc mockMvc;
  @Autowired private ObjectMapper json;

  @Test
  void activityReachesLambdaSqsAndTheLeaderboard() throws Exception {
    String start = LocalDate.now(ZoneOffset.UTC).minusDays(1).toString();
    String end = LocalDate.now(ZoneOffset.UTC).plusDays(1).toString();
    String today = LocalDate.now(ZoneOffset.UTC).toString();
    MvcResult created =
        mockMvc
            .perform(
                post("/challenges")
                    .header("Authorization", bearer("MANAGER"))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        """
                        {"title":"Chain run","activityType":"RUN","startDate":"%s","endDate":"%s"}
                        """
                            .formatted(start, end)))
            .andExpect(status().isCreated())
            .andReturn();
    UUID challengeId =
        UUID.fromString(
            json.readTree(created.getResponse().getContentAsString()).get("id").asText());
    mockMvc
        .perform(
            post("/challenges/" + challengeId + "/join")
                .header("Authorization", bearer("EMPLOYEE"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
        .andExpect(status().isCreated());
    publishActivity(challengeId, today);
    long deadline = System.currentTimeMillis() + 150_000;
    String score = "0";
    while (System.currentTimeMillis() < deadline) {
      MvcResult board =
          mockMvc
              .perform(
                  get("/challenges/" + challengeId + "/leaderboard")
                      .param("scope", "individual")
                      .header("Authorization", bearer("EMPLOYEE")))
              .andExpect(status().isOk())
              .andReturn();
      var rows = json.readTree(board.getResponse().getContentAsString());
      if (!rows.isEmpty()) {
        score = rows.get(0).get("score").asText();
        if (new java.math.BigDecimal(score).compareTo(java.math.BigDecimal.ONE) >= 0) {
          break;
        }
      }
      Thread.sleep(1000);
    }
    assertThat(new java.math.BigDecimal(score)).isGreaterThanOrEqualTo(java.math.BigDecimal.ONE);
  }

  private void publishActivity(UUID challengeId, String today) throws Exception {
    byte[] zip = lambdaZip();
    try (LambdaClient lambda = lambda()) {
      lambda.updateFunctionCode(
          request ->
              request.functionName("streak-badge-processor").zipFile(SdkBytes.fromByteArray(zip)));
      long deadline = System.currentTimeMillis() + 60_000;
      while (System.currentTimeMillis() < deadline) {
        FunctionConfiguration configuration =
            lambda
                .getFunction(request -> request.functionName("streak-badge-processor"))
                .configuration();
        if ("Active".equals(configuration.stateAsString())
            && "Successful".equals(configuration.lastUpdateStatusAsString())) {
          break;
        }
        Thread.sleep(1000);
      }
    }
    String eventId = UUID.randomUUID().toString();
    String detail =
        """
        {"eventId":"%s","userId":"%s","teamId":"%s","habitId":"%s","challengeId":"%s","activityType":"RUN","value":1,"occurredAt":"%s","activityDate":"%s"}
        """
            .formatted(
                eventId,
                USER,
                TEAM,
                UUID.randomUUID(),
                challengeId,
                Instant.now().toString(),
                today);
    try (EventBridgeClient events = events()) {
      var result =
          events.putEvents(
              request ->
                  request.entries(
                      PutEventsRequestEntry.builder()
                          .eventBusName("teampulse-bus")
                          .source("teampulse.tracking")
                          .detailType("ActivityCompleted")
                          .detail(detail)
                          .build()));
      assertThat(result.failedEntryCount()).isZero();
    }
  }

  static boolean localStackUp() {
    try {
      HttpResponse<Void> response =
          HttpClient.newHttpClient()
              .send(
                  HttpRequest.newBuilder(URI.create("http://localhost:4566/_localstack/health"))
                      .GET()
                      .build(),
                  HttpResponse.BodyHandlers.discarding());
      return response.statusCode() == 200;
    } catch (Exception ex) {
      return false;
    }
  }

  private static String queueUrl() {
    try (SqsClient sqs = sqs()) {
      return sqs.getQueueUrl(request -> request.queueName("challenge-progress-q")).queueUrl();
    }
  }

  private static byte[] lambdaZip() throws Exception {
    Path root = Path.of("").toAbsolutePath();
    while (root != null
        && !Files.exists(root.resolve("lambdas/streak-badge-processor/handler.py"))) {
      root = root.getParent();
    }
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
      add(zip, root.resolve("lambdas/streak-badge-processor/handler.py"), "handler.py");
      try (var files = Files.list(root.resolve("lambdas/common"))) {
        for (Path file : files.filter(path -> path.toString().endsWith(".py")).toList()) {
          add(zip, file, "common/" + file.getFileName());
        }
      }
      try (var files = Files.list(root.resolve("contracts/events"))) {
        for (Path file : files.filter(path -> path.toString().endsWith(".schema.json")).toList()) {
          add(zip, file, "contracts/events/" + file.getFileName());
        }
      }
    }
    return bytes.toByteArray();
  }

  private static void add(ZipOutputStream zip, Path file, String name) throws Exception {
    zip.putNextEntry(new ZipEntry(name));
    zip.write(Files.readAllBytes(file));
    zip.closeEntry();
  }

  private static String bearer(String role) {
    return "Bearer " + TestJwt.token(KEYS, USER, role, TEAM, "Chain Runner");
  }

  private static LambdaClient lambda() {
    return LambdaClient.builder()
        .region(Region.US_EAST_1)
        .endpointOverride(LOCALSTACK)
        .credentialsProvider(credentials())
        .build();
  }

  private static EventBridgeClient events() {
    return EventBridgeClient.builder()
        .region(Region.US_EAST_1)
        .endpointOverride(LOCALSTACK)
        .credentialsProvider(credentials())
        .build();
  }

  private static SqsClient sqs() {
    return SqsClient.builder()
        .region(Region.US_EAST_1)
        .endpointOverride(LOCALSTACK)
        .credentialsProvider(credentials())
        .build();
  }

  private static StaticCredentialsProvider credentials() {
    return StaticCredentialsProvider.create(AwsBasicCredentials.create("test", "test"));
  }
}
