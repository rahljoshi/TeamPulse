package com.teampulse.tracking.outbox;

import com.teampulse.tracking.config.EventBridgeProperties;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class OutboxScheduler {

  private final OutboxPublisher publisher;

  public OutboxScheduler(OutboxPublisher publisher, EventBridgeProperties properties) {
    this.publisher = publisher;
    if (properties.getPublishDelayMs() <= 0) {
      throw new IllegalStateException("teampulse.events.publish-delay-ms must be positive");
    }
  }

  @Scheduled(fixedDelayString = "${teampulse.events.publish-delay-ms}")
  public void publish() {
    publisher.publishPending();
  }
}
