package com.teampulse.challenge.challenge;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.io.Serializable;
import java.util.UUID;

@Embeddable
public class ParticipantKey implements Serializable {

  @Column(name = "challenge_id")
  private UUID challengeId;

  @Column(name = "user_id")
  private UUID userId;

  protected ParticipantKey() {}

  public ParticipantKey(UUID challengeId, UUID userId) {
    this.challengeId = challengeId;
    this.userId = userId;
  }

  public UUID getChallengeId() {
    return challengeId;
  }

  public UUID getUserId() {
    return userId;
  }

  @Override
  public boolean equals(Object other) {
    if (this == other) {
      return true;
    }
    if (!(other instanceof ParticipantKey key)) {
      return false;
    }
    return challengeId.equals(key.challengeId) && userId.equals(key.userId);
  }

  @Override
  public int hashCode() {
    return challengeId.hashCode() * 31 + userId.hashCode();
  }
}
