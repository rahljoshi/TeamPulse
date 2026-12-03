package com.teampulse.challenge.badge;

import java.io.Serializable;
import java.util.UUID;

public class UserBadgeKey implements Serializable {

  private UUID userId;
  private UUID badgeId;

  public UserBadgeKey() {}

  public UserBadgeKey(UUID userId, UUID badgeId) {
    this.userId = userId;
    this.badgeId = badgeId;
  }

  @Override
  public boolean equals(Object other) {
    if (this == other) {
      return true;
    }
    if (!(other instanceof UserBadgeKey key)) {
      return false;
    }
    return userId.equals(key.userId) && badgeId.equals(key.badgeId);
  }

  @Override
  public int hashCode() {
    return userId.hashCode() * 31 + badgeId.hashCode();
  }
}
