package com.teampulse.tracking.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "teampulse.events")
public class EventBridgeProperties {

  private String endpoint = "";
  private String busName = "";
  private String region = "";
  private String source = "";
  private String detailType = "";
  private int publishDelayMs = 2000;
  private int batchSize = 10;
  private int maxAttempts = 5;
  private Duration retryBackoff = Duration.ofSeconds(2);
  private Duration publishedRetention = Duration.ofDays(7);
  private String accessKey = "";
  private String secretKey = "";

  public String getEndpoint() {
    return endpoint;
  }

  public void setEndpoint(String endpoint) {
    this.endpoint = endpoint;
  }

  public String getBusName() {
    return busName;
  }

  public void setBusName(String busName) {
    this.busName = busName;
  }

  public String getRegion() {
    return region;
  }

  public void setRegion(String region) {
    this.region = region;
  }

  public String getSource() {
    return source;
  }

  public void setSource(String source) {
    this.source = source;
  }

  public String getDetailType() {
    return detailType;
  }

  public void setDetailType(String detailType) {
    this.detailType = detailType;
  }

  public int getPublishDelayMs() {
    return publishDelayMs;
  }

  public void setPublishDelayMs(int publishDelayMs) {
    this.publishDelayMs = publishDelayMs;
  }

  public int getBatchSize() {
    return batchSize;
  }

  public void setBatchSize(int batchSize) {
    this.batchSize = batchSize;
  }

  public int getMaxAttempts() {
    return maxAttempts;
  }

  public void setMaxAttempts(int maxAttempts) {
    this.maxAttempts = maxAttempts;
  }

  public Duration getRetryBackoff() {
    return retryBackoff;
  }

  public void setRetryBackoff(Duration retryBackoff) {
    this.retryBackoff = retryBackoff;
  }

  public Duration getPublishedRetention() {
    return publishedRetention;
  }

  public void setPublishedRetention(Duration publishedRetention) {
    this.publishedRetention = publishedRetention;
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
