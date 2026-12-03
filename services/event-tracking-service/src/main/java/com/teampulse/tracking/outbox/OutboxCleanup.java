package com.teampulse.tracking.outbox;

import com.teampulse.tracking.config.EventBridgeProperties;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.time.Clock;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OutboxCleanup {

  private final EventBridgeProperties properties;
  private final Clock clock;

  @PersistenceContext private EntityManager entityManager;

  public OutboxCleanup(EventBridgeProperties properties, Clock clock) {
    this.properties = properties;
    this.clock = clock;
  }

  @Scheduled(fixedDelayString = "${teampulse.events.cleanup-delay-ms}")
  @Transactional
  public int deleteExpired() {
    return entityManager
        .createQuery(
            """
            delete from OutboxEntity o
            where o.publishedAt is not null and o.publishedAt < :cutoff
            """)
        .setParameter("cutoff", clock.instant().minus(properties.getPublishedRetention()))
        .executeUpdate();
  }
}
