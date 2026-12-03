package com.teampulse.insight;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.security.KeyPair;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.eventbridge.EventBridgeClient;
import software.amazon.awssdk.services.eventbridge.model.PutEventsRequestEntry;

@SpringBootTest
@AutoConfigureMockMvc
@EnabledIf("localStackUp")
class InsightChainTest {

  private static final KeyPair KEYS = TestJwt.generate();
  private static final UUID MANAGER = UUID.fromString("00000000-0000-4000-8000-000000000042");
  private static final UUID TEAM = UUID.fromString("10000000-0000-4000-8000-000000000042");

  @DynamicPropertySource
  static void aws(DynamicPropertyRegistry registry) {
    registry.add("teampulse.insights.endpoint", () -> "http://localhost:4566");
    registry.add("teampulse.insights.access-key", () -> "test");
    registry.add("teampulse.insights.secret-key", () -> "test");
    registry.add("teampulse.insights.region", () -> "us-east-1");
    registry.add("teampulse.security.public-key-pem", () -> TestJwt.publicPem(KEYS));
  }

  @Autowired private MockMvc mockMvc;
  @Autowired private ObjectMapper json;

  @Test
  void busEventsShowUpOnTheManagerEndpoint() throws Exception {
    String today = LocalDate.now(ZoneOffset.UTC).toString();
    try (EventBridgeClient events = events()) {
      for (int index = 0; index < 5; index++) {
        String detail =
            """
            {"eventId":"%s","userId":"%s","teamId":"%s","habitId":"%s","activityType":"RUN","value":1,"occurredAt":"%s","activityDate":"%s"}
            """
                .formatted(
                    UUID.randomUUID(),
                    UUID.randomUUID(),
                    TEAM,
                    UUID.randomUUID(),
                    Instant.now(),
                    today);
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
    long deadline = System.currentTimeMillis() + 150_000;
    String count = "0";
    while (System.currentTimeMillis() < deadline) {
      var result =
          mockMvc
              .perform(
                  get("/insights/team/" + TEAM)
                      .param("from", today)
                      .param("to", today)
                      .param("activityType", "RUN")
                      .header(
                          "Authorization",
                          "Bearer " + TestJwt.token(KEYS, MANAGER, "MANAGER", TEAM)))
              .andExpect(status().isOk())
              .andReturn();
      var body = json.readTree(result.getResponse().getContentAsString());
      if (!body.get("allSuppressed").asBoolean() && body.has("totals")) {
        count = body.get("totals").get("totalCount").asText();
        if (new java.math.BigDecimal(count).compareTo(java.math.BigDecimal.valueOf(5)) >= 0) {
          break;
        }
      }
      Thread.sleep(1000);
    }
    assertThat(new java.math.BigDecimal(count))
        .isGreaterThanOrEqualTo(java.math.BigDecimal.valueOf(5));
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

  private static EventBridgeClient events() {
    return EventBridgeClient.builder()
        .region(Region.US_EAST_1)
        .endpointOverride(URI.create("http://localhost:4566"))
        .credentialsProvider(
            StaticCredentialsProvider.create(AwsBasicCredentials.create("test", "test")))
        .build();
  }
}
