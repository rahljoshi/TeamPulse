package com.teampulse.challenge.badge;

import com.teampulse.challenge.config.ChallengeProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.DeleteMessageRequest;
import software.amazon.awssdk.services.sqs.model.Message;
import software.amazon.awssdk.services.sqs.model.ReceiveMessageRequest;

@Component
public class BadgePoller {

  private static final Logger log = LoggerFactory.getLogger(BadgePoller.class);

  private final SqsClient sqs;
  private final ChallengeProperties properties;
  private final BadgeService badges;

  public BadgePoller(SqsClient sqs, ChallengeProperties properties, BadgeService badges) {
    this.sqs = sqs;
    this.properties = properties;
    this.badges = badges;
  }

  @Scheduled(fixedDelayString = "${teampulse.challenges.poll-ms:2000}")
  public void poll() {
    String queueUrl = properties.getBadgeQueueUrl();
    if (queueUrl == null || queueUrl.isBlank()) {
      return;
    }
    var response =
        sqs.receiveMessage(
            ReceiveMessageRequest.builder()
                .queueUrl(queueUrl)
                .maxNumberOfMessages(5)
                .waitTimeSeconds(1)
                .build());
    for (Message message : response.messages()) {
      try {
        badges.apply(message.body());
        sqs.deleteMessage(
            DeleteMessageRequest.builder()
                .queueUrl(queueUrl)
                .receiptHandle(message.receiptHandle())
                .build());
      } catch (IllegalArgumentException ex) {
        log.warn("{\"event\":\"PoisonMessage\",\"messageId\":\"{}\"}", message.messageId());
      } catch (RuntimeException ex) {
        log.warn("{\"event\":\"BadgeRetry\",\"messageId\":\"{}\"}", message.messageId());
      }
    }
  }
}
