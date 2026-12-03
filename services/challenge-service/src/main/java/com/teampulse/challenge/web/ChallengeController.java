package com.teampulse.challenge.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.teampulse.challenge.challenge.ChallengeService;
import com.teampulse.security.AuthenticatedUser;
import com.teampulse.security.CurrentUser;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/challenges")
public class ChallengeController {

  private final ChallengeService challenges;

  public ChallengeController(ChallengeService challenges) {
    this.challenges = challenges;
  }

  @GetMapping
  public List<ChallengeResponse> list(
      @RequestParam(required = false) String status,
      @RequestParam(required = false) String activityType,
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
      @RequestParam(required = false) String q) {
    return challenges.list(status, activityType, from, to, q);
  }

  @PostMapping
  public ResponseEntity<ChallengeResponse> create(
      @CurrentUser AuthenticatedUser user, @Valid @RequestBody CreateChallengeRequest request) {
    return ResponseEntity.status(HttpStatus.CREATED).body(challenges.create(user, request));
  }

  @PostMapping("/{id}/join")
  public ResponseEntity<Void> join(
      @CurrentUser AuthenticatedUser user,
      @PathVariable UUID id,
      @RequestBody(required = false) JsonNode body) {
    if (body != null && (body.has("userId") || body.has("teamId") || body.has("name"))) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "rejected_field");
    }
    boolean created = challenges.join(user, id);
    return ResponseEntity.status(created ? HttpStatus.CREATED : HttpStatus.OK).build();
  }

  @GetMapping("/{id}/leaderboard")
  public Object leaderboard(
      @CurrentUser AuthenticatedUser user, @PathVariable UUID id, @RequestParam String scope) {
    if ("team".equals(scope)) {
      return challenges.teamLeaderboard(id);
    }
    if ("individual".equals(scope)) {
      return challenges.individualLeaderboard(user, id);
    }
    throw new ApiException(HttpStatus.BAD_REQUEST, "validation");
  }
}
