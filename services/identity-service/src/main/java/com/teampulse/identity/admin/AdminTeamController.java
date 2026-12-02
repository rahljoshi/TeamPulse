package com.teampulse.identity.admin;

import com.teampulse.identity.team.TeamResponse;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/admin/teams")
@PreAuthorize("hasRole('ADMIN')")
public class AdminTeamController {

  private final AdminService adminService;

  public AdminTeamController(AdminService adminService) {
    this.adminService = adminService;
  }

  @GetMapping
  public List<TeamResponse> list() {
    return adminService.listTeams();
  }

  @PostMapping
  public ResponseEntity<TeamResponse> create(@Valid @RequestBody CreateTeamRequest request) {
    return ResponseEntity.status(HttpStatus.CREATED).body(adminService.createTeam(request));
  }
}
