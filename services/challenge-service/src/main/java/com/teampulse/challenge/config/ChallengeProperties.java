package com.teampulse.challenge.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "teampulse.challenges")
public class ChallengeProperties {

  private String endpoint = "";
  private String region = "us-east-1";
  private String queueUrl = "";
  private String badgeQueueUrl = "";
  private int dailyPointCap = 10;
  private int pollMs = 2000;
  private String accessKey = "";
  private String secretKey = "";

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

  public String getQueueUrl() {
    return queueUrl;
  }

  public void setQueueUrl(String queueUrl) {
    this.queueUrl = queueUrl;
  }

  public String getBadgeQueueUrl() {
    return badgeQueueUrl;
  }

  public void setBadgeQueueUrl(String badgeQueueUrl) {
    this.badgeQueueUrl = badgeQueueUrl;
  }

  public int getDailyPointCap() {
    return dailyPointCap;
  }

  public void setDailyPointCap(int dailyPointCap) {
    this.dailyPointCap = dailyPointCap;
  }

  public int getPollMs() {
    return pollMs;
  }

  public void setPollMs(int pollMs) {
    this.pollMs = pollMs;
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
}
