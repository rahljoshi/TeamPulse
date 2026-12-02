package com.teampulse.identity.user;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.teampulse.security.Role;
import java.util.UUID;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record UserResponse(UUID id, String email, String displayName, Role role, UUID teamId) {

  public static UserResponse from(UserEntity user) {
    return new UserResponse(
        user.getId(), user.getEmail(), user.getDisplayName(), user.getRole(), user.getTeamId());
  }
}
