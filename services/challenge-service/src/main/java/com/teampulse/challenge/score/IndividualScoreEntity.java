package com.teampulse.challenge.score;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.util.UUID;

@Entity
@Table(name = "individual_scores")
@IdClass(IndividualScoreKey.class)
public class IndividualScoreEntity {

  @Id
  @Column(name = "challenge_id")
  private UUID challengeId;

  @Id
  @Column(name = "user_id")
  private UUID userId;

  @Column(name = "display_name", nullable = false)
  private String displayName;

  @Column(nullable = false)
  private BigDecimal score;

  protected IndividualScoreEntity() {}

  public String getDisplayName() {
    return displayName;
  }

  public BigDecimal getScore() {
    return score;
  }
}
