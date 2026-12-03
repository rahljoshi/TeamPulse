package com.teampulse.insight;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class InsightGuardTest {

  @Test
  void insightCodeDoesNotCallScan() throws Exception {
    Path root = Path.of("src/main/java");
    if (!Files.exists(root)) {
      root = Path.of("services/insight-service/src/main/java");
    }
    try (Stream<Path> files = Files.walk(root)) {
      for (Path file : files.filter(path -> path.toString().endsWith(".java")).toList()) {
        String source = Files.readString(file).toLowerCase();
        assertThat(source).doesNotContain("scan(", "scanrequest", ".scan");
      }
    }
  }

  @Test
  void insightPolicyIsReadOnlyOnTheThreeTables() throws Exception {
    Path policy = Path.of("infra/policies/insight-service.json");
    if (!Files.exists(policy)) {
      policy = Path.of("../../infra/policies/insight-service.json");
    }
    JsonNode tree = new ObjectMapper().readTree(policy.toFile());
    String raw = tree.toString();
    assertThat(raw)
        .doesNotContain(
            "Scan", "TeamActiveMarker", "PutItem", "UpdateItem", "DeleteItem", "BatchWriteItem");
    JsonNode actions = tree.get("Statement").get(0).get("Action");
    assertThat(actions).hasSize(2);
    assertThat(actions.get(0).asText()).isEqualTo("dynamodb:Query");
    assertThat(actions.get(1).asText()).isEqualTo("dynamodb:GetItem");
    String resources = tree.get("Statement").get(0).get("Resource").toString();
    assertThat(resources).contains("UserStreak", "UserDailyStat", "TeamDailyAggregate");
  }
}
