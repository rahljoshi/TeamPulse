package com.teampulse.challenge.challenge;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "challenge_participants")
public class ParticipantEntity {

  @EmbeddedId private ParticipantKey id;

  @Column(name = "team_id", nullable = false)
  private UUID teamId;

  @Column(name = "display_name", nullable = false)
  private String displayName;

  @Column(name = "joined_at", nullable = false)
  private Instant joinedAt;

  protected ParticipantEntity() {}

  public ParticipantEntity(
      UUID challengeId, UUID userId, UUID teamId, String displayName, Instant joinedAt) {
    this.id = new ParticipantKey(challengeId, userId);
    this.teamId = teamId;
    this.displayName = displayName;
    this.joinedAt = joinedAt;
  }

  public UUID getChallengeId() {
    return id.getChallengeId();
  }

  public UUID getUserId() {
    return id.getUserId();
  }

  public UUID getTeamId() {
    return teamId;
  }

  public String getDisplayName() {
    return displayName;
  }

  public Instant getJoinedAt() {
    return joinedAt;
  }
}
