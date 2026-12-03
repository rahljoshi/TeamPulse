package com.teampulse.insight.config;

import java.net.URI;
import java.time.Clock;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;

@Configuration
@EnableConfigurationProperties(InsightProperties.class)
public class InsightConfig {

  @Bean
  DynamoDbClient dynamoDbClient(InsightProperties properties) {
    return DynamoDbClient.builder()
        .region(Region.of(properties.getRegion()))
        .endpointOverride(URI.create(properties.getEndpoint()))
        .credentialsProvider(
            StaticCredentialsProvider.create(
                AwsBasicCredentials.create(properties.getAccessKey(), properties.getSecretKey())))
        .build();
  }

  @Bean
  Clock clock() {
    return Clock.systemUTC();
  }
}
