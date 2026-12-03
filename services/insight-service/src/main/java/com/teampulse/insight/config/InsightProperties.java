package com.teampulse.insight.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "teampulse.insights")
public class InsightProperties {

  private String endpoint = "";
  private String region = "us-east-1";
  private String accessKey = "";
  private String secretKey = "";
  private int minCohortSize = 5;
  private int maxWindowDays = 90;
  private String streakTable = "UserStreak";
  private String dailyStatTable = "UserDailyStat";
  private String aggregateTable = "TeamDailyAggregate";

  public String getEndpoint() {
    return endpoint;
  }

  public void setEndpoint(String endpoint) {
    this.endpoint = endpoint;
  }

  public String getRegion() {
    return region;
  }

  public void setRegion(String region) {
    this.region = region;
  }

  public String getAccessKey() {
    return accessKey;
  }

  public void setAccessKey(String accessKey) {
    this.accessKey = accessKey;
  }

  public String getSecretKey() {
    return secretKey;
  }

  public void setSecretKey(String secretKey) {
    this.secretKey = secretKey;
  }

  public int getMinCohortSize() {
    return minCohortSize;
  }

  public void setMinCohortSize(int minCohortSize) {
    this.minCohortSize = minCohortSize;
  }

  public int getMaxWindowDays() {
    return maxWindowDays;
  }

  public void setMaxWindowDays(int maxWindowDays) {
    this.maxWindowDays = maxWindowDays;
  }

  public String getStreakTable() {
    return streakTable;
  }

  public void setStreakTable(String streakTable) {
    this.streakTable = streakTable;
  }

  public String getDailyStatTable() {
    return dailyStatTable;
  }

  public void setDailyStatTable(String dailyStatTable) {
    this.dailyStatTable = dailyStatTable;
  }

  public String getAggregateTable() {
    return aggregateTable;
  }

  public void setAggregateTable(String aggregateTable) {
    this.aggregateTable = aggregateTable;
  }
}
