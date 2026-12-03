package com.teampulse.tracking.outbox;

import com.teampulse.tracking.config.EventBridgeProperties;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OutboxPublisher {

  static final int PUT_EVENTS_MAX = 10;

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
    @SuppressWarnings("unchecked")
    List<OutboxEntity> batch =
        entityManager
            .createNativeQuery(
                """
                SELECT id, event_type, payload_json, created_at, published_at
                FROM tracking.outbox
                WHERE published_at IS NULL
                ORDER BY created_at
                LIMIT :limit
                FOR UPDATE SKIP LOCKED
                """,
                OutboxEntity.class)
            .setParameter("limit", limit)
            .getResultList();
    if (batch.isEmpty()) {
      return;
    }
    List<Boolean> results = transport.send(batch);
    if (results.size() != batch.size()) {
      return;
    }
    Instant publishedAt = clock.instant();
    for (int i = 0; i < batch.size(); i++) {
      if (Boolean.TRUE.equals(results.get(i))) {
        batch.get(i).setPublishedAt(publishedAt);
      }
    }
  }
}
