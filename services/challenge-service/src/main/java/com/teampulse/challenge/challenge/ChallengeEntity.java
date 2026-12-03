package com.teampulse.challenge.challenge;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "challenges")
public class ChallengeEntity {

  @Id private UUID id;

  @Column(nullable = false)
  private String title;

  @Column(name = "activity_type", nullable = false)
  private String activityType;

  @Column(name = "start_date", nullable = false)
  private LocalDate startDate;

  @Column(name = "end_date", nullable = false)
  private LocalDate endDate;

  protected ChallengeEntity() {}

  public ChallengeEntity(
      UUID id, String title, String activityType, LocalDate startDate, LocalDate endDate) {
    this.id = id;
    this.title = title;
    this.activityType = activityType;
    this.startDate = startDate;
    this.endDate = endDate;
  }

  public UUID getId() {
    return id;
  }

  public String getTitle() {
    return title;
  }

  public String getActivityType() {
    return activityType;
  }

  public LocalDate getStartDate() {
    return startDate;
  }

  public LocalDate getEndDate() {
    return endDate;
  }
}
