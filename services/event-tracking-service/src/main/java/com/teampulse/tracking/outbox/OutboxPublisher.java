package com.teampulse.tracking.outbox;

import com.teampulse.tracking.config.EventBridgeProperties;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OutboxPublisher {

  static final int PUT_EVENTS_MAX = 10;
  public static final int ENTRY_MAX_BYTES = 256 * 1024;

  private static final Logger log = LoggerFactory.getLogger(OutboxPublisher.class);

  private final OutboxTransport transport;
  private final EventBridgeProperties properties;
  private final Clock clock;

  @PersistenceContext private EntityManager entityManager;

  public OutboxPublisher(OutboxTransport transport, EventBridgeProperties properties, Clock clock) {
    this.transport = transport;
    this.properties = properties;
    this.clock = clock;
  }

  @Transactional(propagation = Propagation.REQUIRES_NEW)
  public void publishPending() {
    int limit = Math.min(Math.max(properties.getBatchSize(), 1), PUT_EVENTS_MAX);
    Instant now = clock.instant();
    @SuppressWarnings("unchecked")
    List<OutboxEntity> batch =
        entityManager
            .createNativeQuery(
                """
                SELECT id, event_type, payload_json, created_at, published_at,
                       attempts, next_attempt_at, failed_at
                FROM tracking.outbox
                WHERE published_at IS NULL
                  AND failed_at IS NULL
                  AND (next_attempt_at IS NULL OR next_attempt_at <= :now)
                ORDER BY created_at
                LIMIT :limit
                FOR UPDATE SKIP LOCKED
                """,
                OutboxEntity.class)
            .setParameter("now", now)
            .setParameter("limit", limit)
            .getResultList();
    if (batch.isEmpty()) {
      return;
    }
    List<OutboxEntity> sendable = new ArrayList<>();
    for (OutboxEntity row : batch) {
      if (row.getPayloadJson().getBytes(StandardCharsets.UTF_8).length > ENTRY_MAX_BYTES) {
        markFailed(row, now);
      } else {
        sendable.add(row);
      }
    }
    if (sendable.isEmpty()) {
      return;
    }
    List<Boolean> results = transport.send(sendable);
    if (results.size() != sendable.size()) {
      sendable.forEach(row -> noteFailure(row, now));
      return;
    }
    for (int i = 0; i < sendable.size(); i++) {
      if (Boolean.TRUE.equals(results.get(i))) {
        sendable.get(i).setPublishedAt(now);
      } else {
        noteFailure(sendable.get(i), now);
      }
    }
  }

  private void noteFailure(OutboxEntity row, Instant now) {
    int attempts = row.getAttempts() + 1;
    row.setAttempts(attempts);
    if (attempts >= properties.getMaxAttempts()) {
      markFailed(row, now);
      return;
    }
    row.setNextAttemptAt(now.plus(properties.getRetryBackoff().multipliedBy(attempts)));
  }

  private void markFailed(OutboxEntity row, Instant now) {
    row.setFailedAt(now);
    log.warn(
        "{\"event\":\"OutboxPublishFailed\",\"outboxId\":\"%s\",\"attempts\":%d}"
            .formatted(row.getId(), Math.max(row.getAttempts(), 1)));
  }
}
