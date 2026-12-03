package com.teampulse.challenge.config;

import java.net.URI;
import java.time.Clock;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.sqs.SqsClient;

@Configuration
@EnableConfigurationProperties(ChallengeProperties.class)
public class ChallengeConfig {

  @Bean
  SqsClient sqsClient(ChallengeProperties properties) {
    return SqsClient.builder()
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
