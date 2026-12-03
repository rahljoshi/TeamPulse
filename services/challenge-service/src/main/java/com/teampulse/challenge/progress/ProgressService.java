package com.teampulse.challenge.progress;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.teampulse.challenge.challenge.ChallengeEntity;
import com.teampulse.challenge.challenge.ChallengeRepository;
import com.teampulse.challenge.challenge.ParticipantEntity;
import com.teampulse.challenge.challenge.ParticipantKey;
import com.teampulse.challenge.challenge.ParticipantRepository;
import com.teampulse.challenge.config.ChallengeProperties;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class ProgressService {

  private static final Logger log = LoggerFactory.getLogger(ProgressService.class);

  private final ChallengeRepository challenges;
  private final ParticipantRepository participants;
  private final ProcessedEventRepository processedEvents;
  private final EntityManager entityManager;
  private final TransactionTemplate transactions;
  private final ObjectMapper json;
  private final Clock clock;
  private final ChallengeProperties properties;

  public ProgressService(
      ChallengeRepository challenges,
      ParticipantRepository participants,
      ProcessedEventRepository processedEvents,
      EntityManager entityManager,
      TransactionTemplate transactions,
      ObjectMapper json,
      Clock clock,
      ChallengeProperties properties) {
    this.challenges = challenges;
    this.participants = participants;
    this.processedEvents = processedEvents;
    this.entityManager = entityManager;
    this.transactions = transactions;
    this.json = json;
    this.clock = clock;
    this.properties = properties;
  }

  public void apply(String body) {
    ProgressCommand command = parse(body);
    if (processedEvents.existsById(command.sourceEventId())) {
      return;
    }
    try {
      transactions.executeWithoutResult(status -> applyOnce(command));
    } catch (RuntimeException ex) {
      if (!uniqueViolation(ex)) {
        throw ex;
      }
    }
  }

  private void applyOnce(ProgressCommand command) {
    processedEvents.saveAndFlush(
        new ProcessedEventEntity(command.sourceEventId(), Instant.now(clock)));
    ChallengeEntity challenge = challenges.findById(command.challengeId()).orElse(null);
    ParticipantEntity participant =
        challenge == null
            ? null
            : participants
                .findById(new ParticipantKey(command.challengeId(), command.userId()))
                .orElse(null);
    if (participant == null) {
      ignore(command, "not_participant");
      return;
    }
    if (command.activityDate().isBefore(challenge.getStartDate())
        || command.activityDate().isAfter(challenge.getEndDate())) {
      ignore(command, "out_of_window");
      return;
    }
    LocalDate joinedOn = participant.getJoinedAt().atZone(ZoneOffset.UTC).toLocalDate();
    if (command.activityDate().isBefore(joinedOn)) {
      ignore(command, "before_join");
      return;
    }
    String expected = challenge.getActivityType();
    if (expected != null
        && !expected.isBlank()
        && !expected.equalsIgnoreCase(command.activityType())) {
      ignore(command, "activity_type");
      return;
    }
    BigDecimal applied = capped(command);
    if (applied.signum() == 0) {
      return;
    }
    entityManager
        .createNativeQuery(
            """
            INSERT INTO challenge.team_scores (challenge_id, team_id, score)
            VALUES (:challengeId, :teamId, :delta)
            ON CONFLICT (challenge_id, team_id)
            DO UPDATE SET score = challenge.team_scores.score + EXCLUDED.score
            """)
        .setParameter("challengeId", command.challengeId())
        .setParameter("teamId", command.teamId())
        .setParameter("delta", applied)
        .executeUpdate();
    entityManager
        .createNativeQuery(
            """
            INSERT INTO challenge.individual_scores
                (challenge_id, user_id, display_name, score)
            VALUES (:challengeId, :userId, :displayName, :delta)
            ON CONFLICT (challenge_id, user_id)
            DO UPDATE SET score = challenge.individual_scores.score + EXCLUDED.score
            """)
        .setParameter("challengeId", command.challengeId())
        .setParameter("userId", command.userId())
        .setParameter("displayName", participant.getDisplayName())
        .setParameter("delta", applied)
        .executeUpdate();
  }

  private BigDecimal capped(ProgressCommand command) {
    entityManager
        .createNativeQuery(
            """
            INSERT INTO challenge.daily_points (challenge_id, user_id, activity_date, points)
            VALUES (:challengeId, :userId, :activityDate, 0)
            ON CONFLICT DO NOTHING
            """)
        .setParameter("challengeId", command.challengeId())
        .setParameter("userId", command.userId())
        .setParameter("activityDate", command.activityDate())
        .executeUpdate();
    BigDecimal current =
        new BigDecimal(
            entityManager
                .createNativeQuery(
                    """
                    SELECT points FROM challenge.daily_points
                    WHERE challenge_id = :challengeId
                      AND user_id = :userId
                      AND activity_date = :activityDate
                    FOR UPDATE
                    """)
                .setParameter("challengeId", command.challengeId())
                .setParameter("userId", command.userId())
                .setParameter("activityDate", command.activityDate())
                .getSingleResult()
                .toString());
    BigDecimal applied = command.deltaScore();
    if (applied.signum() > 0) {
      BigDecimal room = BigDecimal.valueOf(properties.getDailyPointCap()).subtract(current);
      if (room.signum() < 0) {
        room = BigDecimal.ZERO;
      }
      if (applied.compareTo(room) > 0) {
        log.info(
            "{\"event\":\"DailyCap\",\"sourceEventId\":\"{}\",\"challengeId\":\"{}\",\"activityDate\":\"{}\",\"applied\":\"{}\"}",
            command.sourceEventId(),
            command.challengeId(),
            command.activityDate(),
            room.toPlainString());
        applied = room;
      }
    }
    if (applied.signum() != 0) {
      entityManager
          .createNativeQuery(
              """
              UPDATE challenge.daily_points
              SET points = points + :applied
              WHERE challenge_id = :challengeId
                AND user_id = :userId
                AND activity_date = :activityDate
              """)
          .setParameter("applied", applied)
          .setParameter("challengeId", command.challengeId())
          .setParameter("userId", command.userId())
          .setParameter("activityDate", command.activityDate())
          .executeUpdate();
    }
    return applied;
  }

  private static void ignore(ProgressCommand command, String reason) {
    log.info(
        "{\"event\":\"ProgressIgnored\",\"reason\":\"{}\",\"sourceEventId\":\"{}\",\"challengeId\":\"{}\"}",
        reason,
        command.sourceEventId(),
        command.challengeId());
  }

  private ProgressCommand parse(String body) {
    try {
      JsonNode root = json.readTree(body);
      JsonNode detail = root.get("detail");
      if (detail == null) {
        detail = root;
      }
      if (detail.isTextual()) {
        detail = json.readTree(detail.asText());
      }
      return new ProgressCommand(
          uuid(detail, "challengeId"),
          uuid(detail, "userId"),
          uuid(detail, "teamId"),
          decimal(detail, "deltaScore"),
          uuid(detail, "sourceEventId"),
          date(detail, "activityDate"),
          required(detail, "activityType").asText());
    } catch (IllegalArgumentException ex) {
      throw ex;
    } catch (RuntimeException ex) {
      throw new IllegalArgumentException("malformed progress message", ex);
    } catch (Exception ex) {
      throw new IllegalArgumentException("malformed progress message", ex);
    }
  }

  private static UUID uuid(JsonNode detail, String field) {
    JsonNode node = required(detail, field);
    try {
      return UUID.fromString(node.asText());
    } catch (IllegalArgumentException ex) {
      throw new IllegalArgumentException(field);
    }
  }

  private static BigDecimal decimal(JsonNode detail, String field) {
    JsonNode node = required(detail, field);
    if (!node.isNumber()) {
      throw new IllegalArgumentException(field);
    }
    return node.decimalValue();
  }

  private static LocalDate date(JsonNode detail, String field) {
    JsonNode node = required(detail, field);
    try {
      return LocalDate.parse(node.asText());
    } catch (DateTimeParseException ex) {
      throw new IllegalArgumentException(field);
    }
  }

  private static JsonNode required(JsonNode detail, String field) {
    JsonNode node = detail.get(field);
    if (node == null || node.isNull() || node.asText().isBlank()) {
      throw new IllegalArgumentException(field);
    }
    return node;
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

  private record ProgressCommand(
      UUID challengeId,
      UUID userId,
      UUID teamId,
      BigDecimal deltaScore,
      UUID sourceEventId,
      LocalDate activityDate,
      String activityType) {}
}
