package com.teampulse.challenge.challenge;

import com.teampulse.challenge.badge.BadgeEntity;
import com.teampulse.challenge.badge.BadgeRepository;
import com.teampulse.challenge.badge.UserBadgeRepository;
import com.teampulse.challenge.score.IndividualScoreRepository;
import com.teampulse.challenge.score.TeamScoreRepository;
import com.teampulse.challenge.web.ApiException;
import com.teampulse.challenge.web.BadgeResponse;
import com.teampulse.challenge.web.ChallengeResponse;
import com.teampulse.challenge.web.CreateChallengeRequest;
import com.teampulse.challenge.web.IndividualScoreResponse;
import com.teampulse.challenge.web.TeamScoreResponse;
import com.teampulse.security.AuthenticatedUser;
import com.teampulse.security.Role;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class ChallengeService {

  private final ChallengeRepository challenges;
  private final ParticipantRepository participants;
  private final TeamScoreRepository teamScores;
  private final IndividualScoreRepository individualScores;
  private final UserBadgeRepository userBadges;
  private final BadgeRepository badges;
  private final TransactionTemplate transactions;
  private final Clock clock;

  public ChallengeService(
      ChallengeRepository challenges,
      ParticipantRepository participants,
      TeamScoreRepository teamScores,
      IndividualScoreRepository individualScores,
      UserBadgeRepository userBadges,
      BadgeRepository badges,
      TransactionTemplate transactions,
      Clock clock) {
    this.challenges = challenges;
    this.participants = participants;
    this.teamScores = teamScores;
    this.individualScores = individualScores;
    this.userBadges = userBadges;
    this.badges = badges;
    this.transactions = transactions;
    this.clock = clock;
  }

  @Transactional(readOnly = true)
  public List<ChallengeResponse> list(
      String status, String activityType, LocalDate from, LocalDate to, String query) {
    LocalDate today = LocalDate.now(clock);
    String wantedStatus = blank(status);
    String wantedActivity = blank(activityType);
    String wantedQuery = blank(query);
    return challenges.findAll().stream()
        .filter(
            challenge -> wantedStatus == null || statusOf(challenge, today).equals(wantedStatus))
        .filter(
            challenge ->
                wantedActivity == null
                    || challenge.getActivityType().equalsIgnoreCase(wantedActivity))
        .filter(challenge -> overlaps(challenge, from, to))
        .filter(
            challenge ->
                wantedQuery == null
                    || challenge
                        .getTitle()
                        .toLowerCase(Locale.ROOT)
                        .contains(wantedQuery.toLowerCase(Locale.ROOT)))
        .map(challenge -> toResponse(challenge, today))
        .toList();
  }

  public ChallengeResponse create(AuthenticatedUser user, CreateChallengeRequest request) {
    if (user.role() != Role.ADMIN && user.role() != Role.MANAGER) {
      throw new ApiException(HttpStatus.FORBIDDEN, "forbidden");
    }
    if (request.endDate().isBefore(request.startDate())) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "validation");
    }
    ChallengeEntity saved =
        transactions.execute(
            status ->
                challenges.save(
                    new ChallengeEntity(
                        UUID.randomUUID(),
                        request.title().trim(),
                        request.activityType().trim(),
                        request.startDate(),
                        request.endDate())));
    return toResponse(saved, LocalDate.now(clock));
  }

  public boolean join(AuthenticatedUser user, UUID challengeId) {
    if (user.teamId() == null) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "team_required");
    }
    if (user.name() == null || user.name().isBlank()) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "name_required");
    }
    if (!challenges.existsById(challengeId)) {
      throw notFound();
    }
    ParticipantKey key = new ParticipantKey(challengeId, user.id());
    if (participants.existsById(key)) {
      return false;
    }
    try {
      transactions.executeWithoutResult(
          status -> {
            participants.save(
                new ParticipantEntity(
                    challengeId, user.id(), user.teamId(), user.name().trim(), Instant.now(clock)));
            participants.flush();
          });
      return true;
    } catch (RuntimeException ex) {
      if (!uniqueViolation(ex)) {
        throw ex;
      }
      if (!participants.existsById(key)) {
        throw ex;
      }
      return false;
    }
  }

  @Transactional(readOnly = true)
  public List<TeamScoreResponse> teamLeaderboard(UUID challengeId) {
    if (!challenges.existsById(challengeId)) {
      throw notFound();
    }
    return teamScores.findByChallengeIdOrderByScoreDesc(challengeId).stream()
        .map(row -> new TeamScoreResponse(row.getTeamId(), row.getScore()))
        .toList();
  }

  @Transactional(readOnly = true)
  public List<IndividualScoreResponse> individualLeaderboard(
      AuthenticatedUser user, UUID challengeId) {
    if (!challenges.existsById(challengeId)
        || !participants.existsById(new ParticipantKey(challengeId, user.id()))) {
      throw notFound();
    }
    return individualScores.findByChallengeIdOrderByScoreDescDisplayNameAsc(challengeId).stream()
        .map(row -> new IndividualScoreResponse(row.getDisplayName(), row.getScore()))
        .toList();
  }

  @Transactional(readOnly = true)
  public List<BadgeResponse> myBadges(AuthenticatedUser user) {
    return userBadges.findByUserIdOrderByAwardedAtAsc(user.id()).stream()
        .map(
            row -> {
              BadgeEntity badge = badges.findById(row.getBadgeId()).orElseThrow();
              return new BadgeResponse(
                  row.getBadgeId(), badge.getCode(), badge.getName(), row.getAwardedAt());
            })
        .toList();
  }

  private static String statusOf(ChallengeEntity challenge, LocalDate today) {
    if (today.isBefore(challenge.getStartDate())) {
      return "UPCOMING";
    }
    if (today.isAfter(challenge.getEndDate())) {
      return "ENDED";
    }
    return "ACTIVE";
  }

  private static boolean overlaps(ChallengeEntity challenge, LocalDate from, LocalDate to) {
    if (from != null && challenge.getEndDate().isBefore(from)) {
      return false;
    }
    return to == null || !challenge.getStartDate().isAfter(to);
  }

  private ChallengeResponse toResponse(ChallengeEntity challenge, LocalDate today) {
    return new ChallengeResponse(
        challenge.getId(),
        challenge.getTitle(),
        challenge.getActivityType(),
        challenge.getStartDate(),
        challenge.getEndDate(),
        statusOf(challenge, today));
  }

  private static String blank(String value) {
    if (value == null || value.isBlank()) {
      return null;
    }
    return value.trim();
  }

  private static boolean uniqueViolation(Throwable error) {
    Throwable current = error;
    while (current != null) {
      if (current instanceof DataIntegrityViolationException) {
        return true;
      }
      current = current.getCause();
    }
    return false;
  }

  private static ApiException notFound() {
    return new ApiException(HttpStatus.NOT_FOUND, "not_found");
  }
}
