package com.teampulse.tracking.event;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "activity_events")
public class ActivityEventEntity {

  @Id private UUID id;

  @Column(name = "user_id", nullable = false)
  private UUID userId;

  @Column(name = "team_id", nullable = false)
  private UUID teamId;

  @Column(name = "habit_id", nullable = false)
  private UUID habitId;

  @Column(name = "challenge_id")
  private UUID challengeId;

  @Column(name = "activity_type", nullable = false, length = 64)
  private String activityType;

  @Column(nullable = false, precision = 18, scale = 4)
  private BigDecimal value;

  @Column(name = "occurred_at", nullable = false)
  private Instant occurredAt;

  @Column(name = "idempotency_key", nullable = false, length = 255)
  private String idempotencyKey;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  protected ActivityEventEntity() {}

  public ActivityEventEntity(
      UUID id,
      UUID userId,
      UUID teamId,
      UUID habitId,
      UUID challengeId,
      String activityType,
      BigDecimal value,
      Instant occurredAt,
      String idempotencyKey,
      Instant createdAt) {
    this.id = id;
    this.userId = userId;
    this.teamId = teamId;
    this.habitId = habitId;
    this.challengeId = challengeId;
    this.activityType = activityType;
    this.value = value;
    this.occurredAt = occurredAt;
    this.idempotencyKey = idempotencyKey;
    this.createdAt = createdAt;
  }

  public UUID getId() {
    return id;
  }

  public UUID getUserId() {
    return userId;
  }

  public UUID getTeamId() {
    return teamId;
  }

  public UUID getHabitId() {
    return habitId;
  }

  public UUID getChallengeId() {
    return challengeId;
  }

  public String getActivityType() {
    return activityType;
  }

  public BigDecimal getValue() {
    return value;
  }

  public Instant getOccurredAt() {
    return occurredAt;
  }

  public String getIdempotencyKey() {
    return idempotencyKey;
  }

  public Instant getCreatedAt() {
    return createdAt;
  }
}
