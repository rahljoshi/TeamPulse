package com.teampulse.habit.habit;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "habits")
public class HabitEntity {

  @Id private UUID id;

  @Column(name = "owner_id", nullable = false)
  private UUID ownerId;

  @Column(name = "team_id")
  private UUID teamId;

  @Column(nullable = false, length = 120)
  private String title;

  @Column(name = "activity_type", nullable = false, length = 64)
  private String activityType;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 16)
  private Visibility visibility;

  @Column(name = "target_per_week", nullable = false)
  private int targetPerWeek;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  @Column(nullable = false)
  private boolean archived;

  protected HabitEntity() {}

  public HabitEntity(
      UUID id,
      UUID ownerId,
      UUID teamId,
      String title,
      String activityType,
      Visibility visibility,
      int targetPerWeek,
      Instant createdAt,
      boolean archived) {
    this.id = id;
    this.ownerId = ownerId;
    this.teamId = teamId;
    this.title = title;
    this.activityType = activityType;
    this.visibility = visibility;
    this.targetPerWeek = targetPerWeek;
    this.createdAt = createdAt;
    this.archived = archived;
  }

  public UUID getId() {
    return id;
  }

  public UUID getOwnerId() {
    return ownerId;
  }

  public UUID getTeamId() {
    return teamId;
  }

  public void setTeamId(UUID teamId) {
    this.teamId = teamId;
  }

  public String getTitle() {
    return title;
  }

  public void setTitle(String title) {
    this.title = title;
  }

  public String getActivityType() {
    return activityType;
  }

  public void setActivityType(String activityType) {
    this.activityType = activityType;
  }

  public Visibility getVisibility() {
    return visibility;
  }

  public void setVisibility(Visibility visibility) {
    this.visibility = visibility;
  }

  public int getTargetPerWeek() {
    return targetPerWeek;
  }

  public void setTargetPerWeek(int targetPerWeek) {
    this.targetPerWeek = targetPerWeek;
  }

  public Instant getCreatedAt() {
    return createdAt;
  }

  public boolean isArchived() {
    return archived;
  }

  public void setArchived(boolean archived) {
    this.archived = archived;
  }
}
