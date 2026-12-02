package com.teampulse.identity.team;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.UUID;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record TeamResponse(UUID id, String name, UUID managerId) {

  public static TeamResponse from(TeamEntity team) {
    return new TeamResponse(team.getId(), team.getName(), team.getManagerId());
  }
}
