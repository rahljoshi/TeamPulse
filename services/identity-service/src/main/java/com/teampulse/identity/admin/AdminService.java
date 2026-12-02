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
import org.springframework.transaction.annotation.Transactional;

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

  @Transactional
  public UserResponse createUser(CreateUserRequest request) {
    String email = AuthService.normalize(request.email());
    if (users.existsByEmail(email)) {
      throw new ApiException(HttpStatus.CONFLICT, "email_taken");
    }
    if (request.role() != Role.ADMIN && request.teamId() == null) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "team_required");
    }
    TeamEntity managedTeam = null;
    if (request.teamId() != null) {
      managedTeam =
          teams
              .findById(request.teamId())
              .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "unknown_team"));
    }
    if (request.role() == Role.MANAGER && managedTeam.getManagerId() != null) {
      throw new ApiException(HttpStatus.CONFLICT, "manager_taken");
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
    UserEntity saved = users.save(user);
    if (request.role() == Role.MANAGER) {
      managedTeam.setManagerId(saved.getId());
      teams.save(managedTeam);
    }
    return UserResponse.from(saved);
  }

  public List<TeamResponse> listTeams() {
    return teams.findAll().stream().map(TeamResponse::from).toList();
  }

  @Transactional
  public TeamResponse createTeam(CreateTeamRequest request) {
    UserEntity manager = null;
    if (request.managerId() != null) {
      manager =
          users
              .findById(request.managerId())
              .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "unknown_manager"));
      if (manager.getRole() != Role.MANAGER) {
        throw new ApiException(HttpStatus.BAD_REQUEST, "manager_role");
      }
      if (manager.getTeamId() != null) {
        throw new ApiException(HttpStatus.CONFLICT, "manager_has_team");
      }
    }
    TeamEntity team =
        teams.save(new TeamEntity(UUID.randomUUID(), request.name().trim(), request.managerId()));
    if (manager != null) {
      manager.setTeamId(team.getId());
      users.save(manager);
    }
    return TeamResponse.from(team);
  }
}
