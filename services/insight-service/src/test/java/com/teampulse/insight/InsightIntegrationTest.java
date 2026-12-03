package com.teampulse.insight;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.security.KeyPair;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.containers.localstack.LocalStackContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.AttributeDefinition;
import software.amazon.awssdk.services.dynamodb.model.AttributeValue;
import software.amazon.awssdk.services.dynamodb.model.BillingMode;
import software.amazon.awssdk.services.dynamodb.model.CreateTableRequest;
import software.amazon.awssdk.services.dynamodb.model.KeySchemaElement;
import software.amazon.awssdk.services.dynamodb.model.KeyType;
import software.amazon.awssdk.services.dynamodb.model.PutItemRequest;
import software.amazon.awssdk.services.dynamodb.model.ScalarAttributeType;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class InsightIntegrationTest {

  private static final KeyPair KEYS = TestJwt.generate();
  private static final UUID MANAGER = UUID.fromString("00000000-0000-4000-8000-000000000002");
  private static final UUID OTHER_MANAGER = UUID.fromString("00000000-0000-4000-8000-000000000003");
  private static final UUID EMPLOYEE = UUID.fromString("00000000-0000-4000-8000-000000000011");
  private static final UUID OTHER_USER = UUID.fromString("00000000-0000-4000-8000-000000000099");
  private static final UUID ALPHA = UUID.fromString("10000000-0000-4000-8000-000000000001");
  private static final UUID BETA = UUID.fromString("10000000-0000-4000-8000-000000000002");
  private static final UUID TINY = UUID.fromString("10000000-0000-4000-8000-000000000003");
  private static final String EMAIL = "alpha1@teampulse.local";
  private static final String DISPLAY_NAME = "Alpha 1";
  private static final String HASH =
      "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";

  @Container
  static final LocalStackContainer LOCALSTACK =
      new LocalStackContainer(DockerImageName.parse("localstack/localstack:4"))
          .withServices(LocalStackContainer.Service.DYNAMODB);

  @DynamicPropertySource
  static void aws(DynamicPropertyRegistry registry) {
    registry.add("teampulse.insights.endpoint", () -> LOCALSTACK.getEndpoint().toString());
    registry.add("teampulse.insights.access-key", LOCALSTACK::getAccessKey);
    registry.add("teampulse.insights.secret-key", LOCALSTACK::getSecretKey);
    registry.add("teampulse.insights.region", LOCALSTACK::getRegion);
    registry.add("teampulse.security.public-key-pem", () -> TestJwt.publicPem(KEYS));
  }

  @Autowired private MockMvc mockMvc;
  @Autowired private ObjectMapper json;

  @BeforeAll
  static void tables() {
    try (DynamoDbClient dynamo = client()) {
      create(dynamo, "UserStreak", "userId", "activityType");
      create(dynamo, "UserDailyStat", "userId", "sk");
      create(dynamo, "TeamDailyAggregate", "teamId", "sk");
      create(dynamo, "TeamActiveMarker", "markerId", null);
      String day = LocalDate.now(ZoneOffset.UTC).toString();
      put(
          dynamo,
          "UserStreak",
          Map.of(
              "userId",
              AttributeValue.fromS(EMPLOYEE.toString()),
              "activityType",
              AttributeValue.fromS("RUN"),
              "currentStreak",
              AttributeValue.fromN("4"),
              "longestStreak",
              AttributeValue.fromN("6"),
              "lastActivityDate",
              AttributeValue.fromS(day)));
      put(
          dynamo,
          "UserStreak",
          Map.of(
              "userId",
              AttributeValue.fromS(OTHER_USER.toString()),
              "activityType",
              AttributeValue.fromS("SECRET"),
              "currentStreak",
              AttributeValue.fromN("9"),
              "longestStreak",
              AttributeValue.fromN("9"),
              "lastActivityDate",
              AttributeValue.fromS(day),
              "email",
              AttributeValue.fromS(EMAIL)));
      put(
          dynamo,
          "UserDailyStat",
          Map.of(
              "userId",
              AttributeValue.fromS(EMPLOYEE.toString()),
              "sk",
              AttributeValue.fromS(day + "#RUN"),
              "count",
              AttributeValue.fromN("2"),
              "value",
              AttributeValue.fromN("3")));
      put(
          dynamo,
          "UserDailyStat",
          Map.of(
              "userId",
              AttributeValue.fromS(OTHER_USER.toString()),
              "sk",
              AttributeValue.fromS(day + "#SECRET"),
              "count",
              AttributeValue.fromN("8"),
              "value",
              AttributeValue.fromN("8")));
      aggregate(dynamo, ALPHA, day, "6", "12", "18");
      aggregate(dynamo, TINY, day, "3", "77", "88");
      aggregate(dynamo, BETA, day, "6", "7", "7");
      put(
          dynamo,
          "TeamActiveMarker",
          Map.of(
              "markerId",
              AttributeValue.fromS(HASH),
              "userId",
              AttributeValue.fromS(EMPLOYEE.toString())));
      dynamo.updateItem(
          request ->
              request
                  .tableName("TeamDailyAggregate")
                  .key(
                      Map.of(
                          "teamId",
                          AttributeValue.fromS("__registry__"),
                          "sk",
                          AttributeValue.fromS("teams")))
                  .updateExpression("ADD teamIds :teams")
                  .expressionAttributeValues(
                      Map.of(
                          ":teams",
                          AttributeValue.fromSs(
                              java.util.List.of(
                                  ALPHA.toString(),
                                  TINY.toString(),
                                  BETA.toString(),
                                  "__registry__")))));
    }
  }

  @Test
  void managerReadsOwnTeamAggregates() throws Exception {
    JsonNode body = team(MANAGER, "MANAGER", ALPHA, ALPHA);
    assertThat(body.get("allSuppressed").asBoolean()).isFalse();
    assertThat(body.get("totals").get("totalCount").decimalValue()).isEqualByComparingTo("12");
    assertThat(body.get("days").get(0).get("suppressed").asBoolean()).isFalse();
    assertThat(body.get("days").get(0).get("activeMembers").decimalValue())
        .isEqualByComparingTo("6");
  }

  @Test
  void managerGetsForbiddenForAnotherTeam() throws Exception {
    mockMvc
        .perform(
            get("/insights/team/" + BETA)
                .param("from", day())
                .param("to", day())
                .header("Authorization", bearer(MANAGER, "MANAGER", ALPHA)))
        .andExpect(status().isForbidden());
  }

  @Test
  void employeeGetsForbiddenOnTeamAndOrg() throws Exception {
    mockMvc
        .perform(
            get("/insights/team/" + ALPHA)
                .param("from", day())
                .param("to", day())
                .header("Authorization", bearer(EMPLOYEE, "EMPLOYEE", ALPHA)))
        .andExpect(status().isForbidden());
    mockMvc
        .perform(
            get("/insights/org")
                .param("from", day())
                .param("to", day())
                .header("Authorization", bearer(EMPLOYEE, "EMPLOYEE", ALPHA)))
        .andExpect(status().isForbidden());
  }

  @Test
  void managerWithNoTeamIdGetsForbidden() throws Exception {
    mockMvc
        .perform(
            get("/insights/team/" + ALPHA)
                .param("from", day())
                .param("to", day())
                .header("Authorization", bearer(OTHER_MANAGER, "MANAGER", null)))
        .andExpect(status().isForbidden());
  }

  @Test
  void tinyTeamIsSuppressed() throws Exception {
    JsonNode body = team(MANAGER, "ADMIN", null, TINY);
    assertThat(body.get("allSuppressed").asBoolean()).isTrue();
    assertThat(body.get("summary").asText()).contains("suppressed");
    assertThat(body.get("days").get(0).get("suppressed").asBoolean()).isTrue();
    assertThat(body.get("days").get(0).has("totalCount")).isFalse();
    assertThat(body.get("days").get(0).has("activeMembers")).isFalse();
    assertThat(body.has("totals")).isFalse();
  }

  @Test
  void teamAndOrgResponsesHaveNoUserIdentifiers() throws Exception {
    String teamBody = team(MANAGER, "MANAGER", ALPHA, ALPHA).toString();
    String orgBody =
        json.readTree(
                mockMvc
                    .perform(
                        get("/insights/org")
                            .param("from", day())
                            .param("to", day())
                            .header("Authorization", bearer(MANAGER, "ADMIN", null)))
                    .andExpect(status().isOk())
                    .andReturn()
                    .getResponse()
                    .getContentAsString())
            .toString();
    for (String body : new String[] {teamBody, orgBody}) {
      assertAbsentIdentifiers(json.readTree(body));
    }
  }

  private static void assertAbsentIdentifiers(JsonNode node) {
    if (node.isObject()) {
      node.fieldNames()
          .forEachRemaining(
              name -> {
                assertThat(name).doesNotContain("userId", "email", "displayName", "hash");
                JsonNode child = node.get(name);
                if ("teamId".equals(name) && child.isTextual()) {
                  return;
                }
                assertAbsentIdentifiers(child);
              });
      return;
    }
    if (node.isArray()) {
      node.forEach(InsightIntegrationTest::assertAbsentIdentifiers);
      return;
    }
    if (node.isTextual()) {
      String text = node.asText();
      assertThat(text)
          .doesNotContain(EMAIL, DISPLAY_NAME, HASH, EMPLOYEE.toString(), OTHER_USER.toString());
      assertThat(text).doesNotMatch("(?i).*[a-z0-9._%+-]+@[a-z0-9.-]+\\.[a-z]{2,}.*");
      assertThat(text)
          .doesNotMatch("(?i).*[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}.*");
    }
  }

  @Test
  void insightsMeReturnsOnlyTheCaller() throws Exception {
    MvcResult result =
        mockMvc
            .perform(
                get("/insights/me")
                    .param("from", day())
                    .param("to", day())
                    .header("Authorization", bearer(EMPLOYEE, "EMPLOYEE", ALPHA)))
            .andExpect(status().isOk())
            .andReturn();
    String body = result.getResponse().getContentAsString();
    assertThat(body).contains("RUN");
    assertThat(body).doesNotContain("SECRET", OTHER_USER.toString(), EMAIL);
    JsonNode tree = json.readTree(body);
    assertThat(tree.get("streaks")).hasSize(1);
    assertThat(tree.get("streaks").get(0).get("currentStreak").asInt()).isEqualTo(4);
    assertThat(tree.get("days").get(0).get("count").asInt()).isEqualTo(2);
  }

  @Test
  void threeUsersOnTwoTypesAreSuppressedAndFiveAreNot() throws Exception {
    UUID small = UUID.fromString("10000000-0000-4000-8000-000000000077");
    UUID large = UUID.fromString("10000000-0000-4000-8000-000000000078");
    try (DynamoDbClient dynamo = client()) {
      dayRows(dynamo, small, "3", "6");
      dayRows(dynamo, large, "5", "8");
    }
    JsonNode suppressed = team(MANAGER, "ADMIN", null, small);
    assertThat(suppressed.get("allSuppressed").asBoolean()).isTrue();
    assertThat(suppressed.toString()).doesNotContain("\"totalCount\"");
    JsonNode shown = team(MANAGER, "ADMIN", null, large);
    assertThat(shown.get("allSuppressed").asBoolean()).isFalse();
    assertThat(shown.get("totals").get("totalCount").decimalValue()).isEqualByComparingTo("8");
    assertThat(shown.get("days").get(0).get("activeMembers").decimalValue())
        .isEqualByComparingTo("5");
  }

  @Test
  void orgTotalsLeaveOutSuppressedTeamDays() throws Exception {
    JsonNode body =
        json.readTree(
            mockMvc
                .perform(
                    get("/insights/org")
                        .param("from", day())
                        .param("to", day())
                        .header("Authorization", bearer(MANAGER, "ADMIN", null)))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andReturn()
                .getResponse()
                .getContentAsString());
    assertThat(body.get("totals").get("totalCount").decimalValue()).isEqualByComparingTo("19");
    assertThat(body.toString()).doesNotContain("77", "88", "__registry__");
  }

  @Test
  void registryIsNotATeamAndABadTeamIdIsRejected() throws Exception {
    mockMvc
        .perform(
            get("/insights/team/not-a-uuid")
                .header("Authorization", bearer(MANAGER, "ADMIN", null)))
        .andExpect(status().isBadRequest())
        .andExpect(header().string("Cache-Control", "no-store"));
    mockMvc
        .perform(
            get("/insights/team/__registry__")
                .header("Authorization", bearer(MANAGER, "ADMIN", null)))
        .andExpect(status().isBadRequest());
    String org =
        mockMvc
            .perform(
                get("/insights/org")
                    .param("from", day())
                    .param("to", day())
                    .header("Authorization", bearer(MANAGER, "ADMIN", null)))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertThat(org).doesNotContain("__registry__");
  }

  @Test
  void insightResponsesAreNotStored() throws Exception {
    mockMvc
        .perform(get("/insights/me").header("Authorization", bearer(EMPLOYEE, "EMPLOYEE", ALPHA)))
        .andExpect(status().isOk())
        .andExpect(header().string("Cache-Control", "no-store"));
  }

  @Test
  void dateOrderTypeAndFormatAreValidated() throws Exception {
    mockMvc
        .perform(
            get("/insights/team/" + ALPHA)
                .param("from", LocalDate.now(ZoneOffset.UTC).plusDays(1).toString())
                .param("to", day())
                .header("Authorization", bearer(MANAGER, "MANAGER", ALPHA)))
        .andExpect(status().isBadRequest());
    mockMvc
        .perform(
            get("/insights/team/" + ALPHA)
                .param("from", "yesterday")
                .param("to", day())
                .header("Authorization", bearer(MANAGER, "MANAGER", ALPHA)))
        .andExpect(status().isBadRequest());
    mockMvc
        .perform(
            get("/insights/team/" + ALPHA)
                .param("from", day())
                .param("to", day())
                .param("activityType", "R".repeat(65))
                .header("Authorization", bearer(MANAGER, "MANAGER", ALPHA)))
        .andExpect(status().isBadRequest());
  }

  @Test
  void windowOverNinetyDaysIsRejected() throws Exception {
    mockMvc
        .perform(
            get("/insights/team/" + ALPHA)
                .param("from", LocalDate.now(ZoneOffset.UTC).minusDays(100).toString())
                .param("to", day())
                .header("Authorization", bearer(MANAGER, "MANAGER", ALPHA)))
        .andExpect(status().isBadRequest())
        .andExpect(
            result ->
                assertThat(result.getResponse().getContentAsString()).contains("window_too_large"));
  }

  private JsonNode team(UUID user, String role, UUID claim, UUID path) throws Exception {
    MvcResult result =
        mockMvc
            .perform(
                get("/insights/team/" + path)
                    .param("from", day())
                    .param("to", day())
                    .header("Authorization", bearer(user, role, claim)))
            .andExpect(status().isOk())
            .andReturn();
    return json.readTree(result.getResponse().getContentAsString());
  }

  private static void dayRows(
      DynamoDbClient dynamo, UUID team, String allMembers, String allCount) {
    putSlice(dynamo, team, "ALL", allMembers, allCount);
    putSlice(dynamo, team, "RUN", "3", "3");
    putSlice(dynamo, team, "WALK", "3", "3");
  }

  private static void putSlice(
      DynamoDbClient dynamo, UUID team, String activity, String members, String count) {
    put(
        dynamo,
        "TeamDailyAggregate",
        Map.of(
            "teamId",
            AttributeValue.fromS(team.toString()),
            "sk",
            AttributeValue.fromS(day() + "#" + activity),
            "activeMembers",
            AttributeValue.fromN(members),
            "totalCount",
            AttributeValue.fromN(count),
            "totalValue",
            AttributeValue.fromN(count)));
  }

  private static void aggregate(
      DynamoDbClient dynamo, UUID team, String day, String members, String count, String value) {
    put(
        dynamo,
        "TeamDailyAggregate",
        Map.of(
            "teamId",
            AttributeValue.fromS(team.toString()),
            "sk",
            AttributeValue.fromS(day + "#ALL"),
            "activeMembers",
            AttributeValue.fromN(members),
            "totalCount",
            AttributeValue.fromN(count),
            "totalValue",
            AttributeValue.fromN(value),
            "userId",
            AttributeValue.fromS(EMPLOYEE.toString()),
            "email",
            AttributeValue.fromS(EMAIL),
            "displayName",
            AttributeValue.fromS(DISPLAY_NAME),
            "hash",
            AttributeValue.fromS(HASH)));
  }

  private static void put(DynamoDbClient dynamo, String table, Map<String, AttributeValue> item) {
    dynamo.putItem(PutItemRequest.builder().tableName(table).item(item).build());
  }

  private static void create(DynamoDbClient dynamo, String name, String hash, String range) {
    CreateTableRequest.Builder request =
        CreateTableRequest.builder()
            .tableName(name)
            .billingMode(BillingMode.PAY_PER_REQUEST)
            .attributeDefinitions(
                AttributeDefinition.builder()
                    .attributeName(hash)
                    .attributeType(ScalarAttributeType.S)
                    .build())
            .keySchema(
                KeySchemaElement.builder().attributeName(hash).keyType(KeyType.HASH).build());
    if (range != null) {
      request =
          request.attributeDefinitions(
              AttributeDefinition.builder()
                  .attributeName(hash)
                  .attributeType(ScalarAttributeType.S)
                  .build(),
              AttributeDefinition.builder()
                  .attributeName(range)
                  .attributeType(ScalarAttributeType.S)
                  .build());
      request =
          request.keySchema(
              KeySchemaElement.builder().attributeName(hash).keyType(KeyType.HASH).build(),
              KeySchemaElement.builder().attributeName(range).keyType(KeyType.RANGE).build());
    }
    dynamo.createTable(request.build());
  }

  private static DynamoDbClient client() {
    return DynamoDbClient.builder()
        .endpointOverride(LOCALSTACK.getEndpoint())
        .region(Region.of(LOCALSTACK.getRegion()))
        .credentialsProvider(
            StaticCredentialsProvider.create(
                AwsBasicCredentials.create(LOCALSTACK.getAccessKey(), LOCALSTACK.getSecretKey())))
        .build();
  }

  private static String bearer(UUID userId, String role, UUID teamId) {
    return "Bearer " + TestJwt.token(KEYS, userId, role, teamId);
  }

  private static String day() {
    return LocalDate.now(ZoneOffset.UTC).toString();
  }
}
