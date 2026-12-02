package com.teampulse.identity.admin;

import com.teampulse.identity.auth.AuthService;
import com.teampulse.identity.team.TeamEntity;
import com.teampulse.identity.team.TeamRepository;
import com.teampulse.identity.team.TeamResponse;
import com.teampulse.identity.user.UserEntity;
import com.teampulse.identity.user.UserRepository;
import com.teampulse.identity.user.UserResponse;
import com.teampulse.identity.web.ApiException;
import com.teampulse.security.Role;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

@Service
public class AdminService {

  private final UserRepository users;
  private final TeamRepository teams;
  private final PasswordEncoder passwordEncoder;

  public AdminService(UserRepository users, TeamRepository teams, PasswordEncoder passwordEncoder) {
    this.users = users;
    this.teams = teams;
    this.passwordEncoder = passwordEncoder;
  }

  public List<UserResponse> listUsers() {
    return users.findAll().stream().map(UserResponse::from).toList();
  }

  public UserResponse createUser(CreateUserRequest request) {
    String email = AuthService.normalize(request.email());
    if (users.existsByEmail(email)) {
      throw new ApiException(HttpStatus.CONFLICT, "email_taken");
    }
    if (request.role() != Role.ADMIN && request.teamId() == null) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "team_required");
    }
    if (request.teamId() != null && !teams.existsById(request.teamId())) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "unknown_team");
    }
    UserEntity user =
        new UserEntity(
            UUID.randomUUID(),
            email,
            passwordEncoder.encode(request.password()),
            request.displayName().trim(),
            request.role(),
            request.teamId(),
            Instant.now());
    return UserResponse.from(users.save(user));
  }

  public List<TeamResponse> listTeams() {
    return teams.findAll().stream().map(TeamResponse::from).toList();
  }

  public TeamResponse createTeam(CreateTeamRequest request) {
    if (request.managerId() != null && !users.existsById(request.managerId())) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "unknown_manager");
    }
    TeamEntity team = new TeamEntity(UUID.randomUUID(), request.name().trim(), request.managerId());
    return TeamResponse.from(teams.save(team));
  }
}
