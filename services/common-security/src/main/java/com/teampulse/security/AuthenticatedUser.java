package com.teampulse.security;

import java.util.UUID;

public record AuthenticatedUser(UUID id, Role role, UUID teamId, String name) {

  public AuthenticatedUser(UUID id, Role role, UUID teamId) {
    this(id, role, teamId, null);
  }
}
