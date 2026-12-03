package com.teampulse.insight.insight;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.teampulse.insight.config.InsightProperties;
import com.teampulse.insight.web.ApiException;
import com.teampulse.security.AuthenticatedUser;
import com.teampulse.security.Role;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.AttributeValue;
import software.amazon.awssdk.services.dynamodb.model.GetItemRequest;
import software.amazon.awssdk.services.dynamodb.model.QueryRequest;

@Service
public class InsightService {

  static final String REGISTRY_TEAM = "__registry__";
  static final String REGISTRY_KEY = "teams";

  private final DynamoReads dynamo;
  private final InsightProperties properties;
  private final Clock clock;

  public InsightService(DynamoDbClient dynamo, InsightProperties properties, Clock clock) {
    this.dynamo = new DynamoReads(dynamo);
    this.properties = properties;
    this.clock = clock;
  }

  public PersonalInsight me(AuthenticatedUser user, LocalDate from, LocalDate to) {
    Window window = window(from, to);
    List<Map<String, AttributeValue>> streaks =
        dynamo.query(
            QueryRequest.builder()
                .tableName(properties.getStreakTable())
                .keyConditionExpression("userId = :user")
                .expressionAttributeValues(
                    Map.of(":user", AttributeValue.fromS(user.id().toString())))
                .build());
    List<Map<String, AttributeValue>> stats =
        dynamo.query(
            QueryRequest.builder()
                .tableName(properties.getDailyStatTable())
                .keyConditionExpression("userId = :user AND sk BETWEEN :start AND :end")
                .expressionAttributeValues(
                    Map.of(
                        ":user",
                        AttributeValue.fromS(user.id().toString()),
                        ":start",
                        AttributeValue.fromS(window.from().toString()),
                        ":end",
                        AttributeValue.fromS(window.to() + "#~")))
                .build());
    List<StreakInsight> streakRows =
        streaks.stream()
            .map(
                row ->
                    new StreakInsight(
                        text(row, "activityType"),
                        number(row, "currentStreak").longValue(),
                        number(row, "longestStreak").longValue(),
                        text(row, "lastActivityDate")))
            .sorted(Comparator.comparing(StreakInsight::activityType))
            .toList();
    List<DailyCount> days = new ArrayList<>();
    Map<String, Long> trend = new TreeMap<>();
    for (Map<String, AttributeValue> row : stats) {
      String sk = text(row, "sk");
      int hash = sk.indexOf('#');
      if (hash < 0) {
        continue;
      }
      String date = sk.substring(0, hash);
      String activity = sk.substring(hash + 1);
      long count = number(row, "count").longValue();
      days.add(new DailyCount(date, activity, count, number(row, "value")));
      trend.merge(date, count, Long::sum);
    }
    days.sort(Comparator.comparing(DailyCount::date).thenComparing(DailyCount::activityType));
    return new PersonalInsight(
        streakRows,
        days,
        trend.entrySet().stream()
            .map(entry -> new TrendPoint(entry.getKey(), entry.getValue()))
            .toList());
  }

  public AggregateInsight team(
      AuthenticatedUser user, UUID teamId, LocalDate from, LocalDate to, String activityType) {
    if (user.role() == Role.EMPLOYEE) {
      throw forbidden();
    }
    if (user.role() == Role.MANAGER && (user.teamId() == null || !user.teamId().equals(teamId))) {
      throw forbidden();
    }
    checkActivity(activityType);
    Window window = window(from, to);
    return aggregate(List.of(teamId.toString()), window, activityType, teamId.toString());
  }

  public AggregateInsight org(
      AuthenticatedUser user, LocalDate from, LocalDate to, String activityType) {
    if (user.role() != Role.ADMIN) {
      throw forbidden();
    }
    checkActivity(activityType);
    Window window = window(from, to);
    Map<String, AttributeValue> registry =
        dynamo.get(
            GetItemRequest.builder()
                .tableName(properties.getAggregateTable())
                .key(
                    Map.of(
                        "teamId",
                        AttributeValue.fromS(REGISTRY_TEAM),
                        "sk",
                        AttributeValue.fromS(REGISTRY_KEY)))
                .build());
    List<String> teams = new ArrayList<>();
    if (registry != null
        && registry.get("teamIds") != null
        && registry.get("teamIds").ss() != null) {
      teams.addAll(registry.get("teamIds").ss());
    }
    return aggregate(teams, window, activityType, null);
  }

  private AggregateInsight aggregate(
      List<String> teamIds, Window window, String activityType, String teamId) {
    Map<String, Bucket> buckets = new TreeMap<>();
    for (String id : teamIds) {
      if (REGISTRY_TEAM.equals(id)) {
        continue;
      }
      List<Map<String, AttributeValue>> rows =
          dynamo.query(
              QueryRequest.builder()
                  .tableName(properties.getAggregateTable())
                  .keyConditionExpression("teamId = :team AND sk BETWEEN :start AND :end")
                  .expressionAttributeValues(
                      Map.of(
                          ":team",
                          AttributeValue.fromS(id),
                          ":start",
                          AttributeValue.fromS(window.from().toString()),
                          ":end",
                          AttributeValue.fromS(window.to() + "#~")))
                  .build());
      for (Map<String, AttributeValue> row : rows) {
        String sk = text(row, "sk");
        int hash = sk.indexOf('#');
        if (hash < 0) {
          continue;
        }
        String date = sk.substring(0, hash);
        String activity = sk.substring(hash + 1);
        boolean allActivities = activityType == null || activityType.isBlank();
        if (allActivities != "ALL".equals(activity)) {
          continue;
        }
        if (!allActivities && !activity.equalsIgnoreCase(activityType.trim())) {
          continue;
        }
        BigDecimal members = number(row, "activeMembers");
        boolean teamSuppressed =
            members.compareTo(BigDecimal.valueOf(properties.getMinCohortSize())) < 0;
        Bucket bucket =
            buckets.computeIfAbsent(date + "#" + activity, key -> new Bucket(date, activity));
        if (teamId != null || !teamSuppressed) {
          bucket.add(number(row, "totalCount"), number(row, "totalValue"), members);
        }
      }
    }
    List<DayInsight> days = new ArrayList<>();
    BigDecimal totalCount = BigDecimal.ZERO;
    BigDecimal totalValue = BigDecimal.ZERO;
    boolean anyShown = false;
    for (Bucket bucket : buckets.values()) {
      boolean suppressed =
          bucket.members.compareTo(BigDecimal.valueOf(properties.getMinCohortSize())) < 0;
      if (suppressed) {
        days.add(new DayInsight(bucket.date, bucket.activityType, true, null, null, null));
      } else {
        anyShown = true;
        totalCount = totalCount.add(bucket.count);
        totalValue = totalValue.add(bucket.value);
        days.add(
            new DayInsight(
                bucket.date,
                bucket.activityType,
                false,
                bucket.count,
                bucket.value,
                bucket.members));
      }
    }
    String summary = null;
    if (!anyShown) {
      summary =
          days.isEmpty()
              ? "No activity in this window."
              : "Every day in this window is suppressed.";
    }
    return new AggregateInsight(
        teamId,
        window.from().toString(),
        window.to().toString(),
        !anyShown,
        summary,
        anyShown ? new Totals(totalCount, totalValue) : null,
        days);
  }

  private static void checkActivity(String activityType) {
    if (activityType != null && activityType.trim().length() > 64) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "validation");
    }
  }

  private Window window(LocalDate from, LocalDate to) {
    LocalDate end = to == null ? LocalDate.now(clock) : to;
    LocalDate start = from == null ? end.minusDays(29) : from;
    if (end.isBefore(start)) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "validation");
    }
    long days = ChronoUnit.DAYS.between(start, end) + 1;
    if (days > properties.getMaxWindowDays()) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "window_too_large");
    }
    return new Window(start, end);
  }

  private static BigDecimal number(Map<String, AttributeValue> row, String name) {
    AttributeValue value = row.get(name);
    if (value == null || value.n() == null) {
      return BigDecimal.ZERO;
    }
    return new BigDecimal(value.n());
  }

  private static String text(Map<String, AttributeValue> row, String name) {
    AttributeValue value = row.get(name);
    return value == null || value.s() == null ? "" : value.s();
  }

  private static ApiException forbidden() {
    return new ApiException(HttpStatus.FORBIDDEN, "forbidden");
  }

  private record Window(LocalDate from, LocalDate to) {}

  private static final class Bucket {
    private final String date;
    private final String activityType;
    private BigDecimal count = BigDecimal.ZERO;
    private BigDecimal value = BigDecimal.ZERO;
    private BigDecimal members = BigDecimal.ZERO;

    private Bucket(String date, String activityType) {
      this.date = date;
      this.activityType = activityType;
    }

    private void add(BigDecimal count, BigDecimal value, BigDecimal members) {
      this.count = this.count.add(count);
      this.value = this.value.add(value);
      this.members = this.members.add(members);
    }
  }

  @JsonInclude(JsonInclude.Include.NON_NULL)
  public record PersonalInsight(
      List<StreakInsight> streaks, List<DailyCount> days, List<TrendPoint> trend) {}

  public record StreakInsight(
      String activityType, long currentStreak, long longestStreak, String lastActivityDate) {}

  public record DailyCount(String date, String activityType, long count, BigDecimal value) {}

  public record TrendPoint(String date, long count) {}

  @JsonInclude(JsonInclude.Include.NON_NULL)
  public record AggregateInsight(
      String teamId,
      String from,
      String to,
      boolean allSuppressed,
      String summary,
      Totals totals,
      List<DayInsight> days) {}

  public record Totals(BigDecimal totalCount, BigDecimal totalValue) {}

  @JsonInclude(JsonInclude.Include.NON_NULL)
  public record DayInsight(
      String date,
      String activityType,
      boolean suppressed,
      BigDecimal totalCount,
      BigDecimal totalValue,
      BigDecimal activeMembers) {}
}
