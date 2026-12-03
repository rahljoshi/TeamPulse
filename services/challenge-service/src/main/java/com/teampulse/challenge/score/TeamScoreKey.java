package com.teampulse.challenge.score;

import java.io.Serializable;
import java.util.UUID;

public class TeamScoreKey implements Serializable {

  private UUID challengeId;
  private UUID teamId;

  public TeamScoreKey() {}

  @Override
  public boolean equals(Object other) {
    if (this == other) {
      return true;
    }
    if (!(other instanceof TeamScoreKey key)) {
      return false;
    }
    return challengeId.equals(key.challengeId) && teamId.equals(key.teamId);
  }

  @Override
  public int hashCode() {
    return challengeId.hashCode() * 31 + teamId.hashCode();
  }
}
