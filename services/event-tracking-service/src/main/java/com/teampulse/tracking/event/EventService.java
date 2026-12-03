package com.teampulse.tracking.event;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.teampulse.security.AuthenticatedUser;
import com.teampulse.tracking.config.EventBridgeProperties;
import com.teampulse.tracking.config.TrackingProperties;
import com.teampulse.tracking.outbox.OutboxEntity;
import com.teampulse.tracking.outbox.OutboxRepository;
import com.teampulse.tracking.web.ApiException;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class EventService {

  private final ActivityEventRepository events;
  private final OutboxRepository outbox;
  private final ObjectMapper json;
  private final Validator validator;
  private final Clock clock;
  private final TrackingProperties tracking;
  private final EventBridgeProperties eventBridge;
  private final TransactionTemplate transactions;

  public EventService(
      ActivityEventRepository events,
      OutboxRepository outbox,
      ObjectMapper json,
      Validator validator,
      Clock clock,
      TrackingProperties tracking,
      EventBridgeProperties eventBridge,
      TransactionTemplate transactions) {
    this.events = events;
    this.outbox = outbox;
    this.json = json;
    this.validator = validator;
    this.clock = clock;
    this.tracking = tracking;
    this.eventBridge = eventBridge;
    this.transactions = transactions;
  }

  public RecordResult record(AuthenticatedUser user, String idempotencyKey, JsonNode body) {
    String key = requiredKey(idempotencyKey);
    if (body.has("userId") || body.has("teamId")) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "rejected_field");
    }
    if (user.teamId() == null) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "team_required");
    }
    RecordEventRequest request = convert(body);
    validate(request);
    Instant now = clock.instant();
    if (request.occurredAt().isAfter(now.plus(tracking.getOccurredAtFutureTolerance()))) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "occurred_at_future");
    }
    if (request.occurredAt().isBefore(now.minus(tracking.getOccurredAtMaxAge()))) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "occurred_at_too_old");
    }
    Optional<ActivityEventEntity> existing = events.findByUserIdAndIdempotencyKey(user.id(), key);
    if (existing.isPresent()) {
      return replay(existing.get(), request);
    }
    try {
      EventResponse created = transactions.execute(status -> insert(user, key, request, now));
      return new RecordResult(created, true);
    } catch (RuntimeException ex) {
      if (!isUniqueViolation(ex)) {
        throw ex;
      }
      return replay(
          events.findByUserIdAndIdempotencyKey(user.id(), key).orElseThrow(() -> ex), request);
    }
  }

  private RecordResult replay(ActivityEventEntity existing, RecordEventRequest request) {
    if (!sameRequest(existing, request)) {
      throw new ApiException(HttpStatus.CONFLICT, "idempotency_conflict");
    }
    return new RecordResult(EventResponse.from(existing), false);
  }

  private static boolean sameRequest(ActivityEventEntity event, RecordEventRequest request) {
    return event.getHabitId().equals(request.habitId())
        && Objects.equals(event.getChallengeId(), request.challengeId())
        && event.getActivityType().equals(request.activityType().trim())
        && event.getValue().compareTo(request.value()) == 0
        && event.getOccurredAt().equals(request.occurredAt());
  }

  private static boolean isUniqueViolation(Throwable error) {
    Throwable current = error;
    while (current != null) {
      if (current instanceof DataIntegrityViolationException) {
        return true;
      }
      current = current.getCause();
    }
    return false;
  }

  @Transactional(readOnly = true)
  public List<EventResponse> listMine(
      AuthenticatedUser user, LocalDate from, LocalDate to, String activityType) {
    String activity = blankToNull(activityType);
    return events.findByUserIdOrderByOccurredAtAsc(user.id()).stream()
        .filter(event -> matches(event, from, to, activity))
        .map(EventResponse::from)
        .toList();
  }

  private EventResponse insert(
      AuthenticatedUser user, String key, RecordEventRequest request, Instant now) {
    ActivityEventEntity event =
        new ActivityEventEntity(
            UUID.randomUUID(),
            user.id(),
            user.teamId(),
            request.habitId(),
            request.challengeId(),
            request.activityType().trim(),
            request.value(),
            request.occurredAt(),
            key,
            now);
    events.save(event);
    try {
      String payload =
          json.writeValueAsString(ActivityCompletedPayload.from(event, tracking.streakZoneId()));
      outbox.save(new OutboxEntity(event.getId(), eventBridge.getDetailType(), payload, now, null));
    } catch (JsonProcessingException ex) {
      throw new IllegalStateException("Could not write ActivityCompleted payload", ex);
    }
    return EventResponse.from(event);
  }

  private RecordEventRequest convert(JsonNode body) {
    try {
      return json.treeToValue(body, RecordEventRequest.class);
    } catch (JsonProcessingException ex) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "validation");
    }
  }

  private void validate(RecordEventRequest request) {
    Set<ConstraintViolation<RecordEventRequest>> violations = validator.validate(request);
    if (!violations.isEmpty()) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "validation");
    }
  }

  private static String requiredKey(String idempotencyKey) {
    if (idempotencyKey == null || idempotencyKey.isBlank()) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "idempotency_key_required");
    }
    String key = idempotencyKey.trim();
    if (key.length() > 255) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "idempotency_key_required");
    }
    return key;
  }

  private static boolean matches(
      ActivityEventEntity event, LocalDate from, LocalDate to, String activityType) {
    if (activityType != null && !event.getActivityType().equalsIgnoreCase(activityType)) {
      return false;
    }
    LocalDate occurred = event.getOccurredAt().atZone(ZoneOffset.UTC).toLocalDate();
    if (from != null && occurred.isBefore(from)) {
      return false;
    }
    return to == null || !occurred.isAfter(to);
  }

  private static String blankToNull(String value) {
    if (value == null || value.isBlank()) {
      return null;
    }
    return value.trim();
  }

  public record RecordResult(EventResponse event, boolean created) {}
}
