package com.teampulse.challenge.score;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.util.UUID;

@Entity
@Table(name = "team_scores")
@IdClass(TeamScoreKey.class)
public class TeamScoreEntity {

  @Id
  @Column(name = "challenge_id")
  private UUID challengeId;

  @Id
  @Column(name = "team_id")
  private UUID teamId;

  @Column(nullable = false)
  private BigDecimal score;

  protected TeamScoreEntity() {}

  public UUID getTeamId() {
    return teamId;
  }

  public BigDecimal getScore() {
    return score;
  }
}
