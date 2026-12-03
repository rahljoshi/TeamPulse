package com.teampulse.challenge.badge;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "user_badges")
@IdClass(UserBadgeKey.class)
public class UserBadgeEntity {

  @Id
  @Column(name = "user_id")
  private UUID userId;

  @Id
  @Column(name = "badge_id")
  private UUID badgeId;

  @Column(name = "awarded_at", nullable = false)
  private Instant awardedAt;

  protected UserBadgeEntity() {}

  public UUID getBadgeId() {
    return badgeId;
  }

  public Instant getAwardedAt() {
    return awardedAt;
  }
}
