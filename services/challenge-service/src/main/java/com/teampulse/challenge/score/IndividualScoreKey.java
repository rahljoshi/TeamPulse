package com.teampulse.challenge.score;

import java.io.Serializable;
import java.util.UUID;

public class IndividualScoreKey implements Serializable {

  private UUID challengeId;
  private UUID userId;

  public IndividualScoreKey() {}

  public IndividualScoreKey(UUID challengeId, UUID userId) {
    this.challengeId = challengeId;
    this.userId = userId;
  }

  @Override
  public boolean equals(Object other) {
    if (this == other) {
      return true;
    }
    if (!(other instanceof IndividualScoreKey key)) {
      return false;
    }
    return challengeId.equals(key.challengeId) && userId.equals(key.userId);
  }

  @Override
  public int hashCode() {
    return challengeId.hashCode() * 31 + userId.hashCode();
  }
}
