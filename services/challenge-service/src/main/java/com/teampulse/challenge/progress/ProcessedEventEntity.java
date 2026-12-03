package com.teampulse.challenge.progress;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "processed_events")
public class ProcessedEventEntity {

  @Id
  @Column(name = "source_event_id")
  private UUID sourceEventId;

  @Column(name = "processed_at", nullable = false)
  private Instant processedAt;

  protected ProcessedEventEntity() {}

  public ProcessedEventEntity(UUID sourceEventId, Instant processedAt) {
    this.sourceEventId = sourceEventId;
    this.processedAt = processedAt;
  }
}
