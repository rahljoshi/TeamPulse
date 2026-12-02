package com.teampulse.habit.habit;

import com.teampulse.habit.web.ApiException;
import com.teampulse.security.AuthenticatedUser;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class HabitService {

  private final HabitRepository habits;

  public HabitService(HabitRepository habits) {
    this.habits = habits;
  }

  @Transactional(readOnly = true)
  public List<HabitResponse> list(
      AuthenticatedUser user,
      String activityType,
      String status,
      LocalDate from,
      LocalDate to,
      String q) {
    Boolean archived = archivedFlag(status);
    String activity = blankToNull(activityType);
    String query = blankToNull(q);
    List<HabitEntity> visible =
        user.teamId() == null
            ? habits.findByOwnerIdOrderByCreatedAtAsc(user.id())
            : habits.findVisible(user.id(), user.teamId());
    return visible.stream()
        .filter(
            habit ->
                habit.getVisibility() != Visibility.PRIVATE || habit.getOwnerId().equals(user.id()))
        .filter(habit -> matches(habit, activity, archived, from, to, query))
        .map(
            habit ->
                habit.getOwnerId().equals(user.id())
                    ? HabitResponse.full(habit)
                    : HabitResponse.titleOnly(habit))
        .toList();
  }

  @Transactional
  public HabitResponse create(AuthenticatedUser user, CreateHabitRequest request) {
    if (request.visibility() == Visibility.TEAM && user.teamId() == null) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "team_required");
    }
    HabitEntity habit =
        new HabitEntity(
            UUID.randomUUID(),
            user.id(),
            user.teamId(),
            request.title().trim(),
            request.activityType().trim(),
            request.visibility(),
            request.targetPerWeek(),
            Instant.now(),
            false);
    return HabitResponse.full(habits.save(habit));
  }

  @Transactional
  public HabitResponse update(AuthenticatedUser user, UUID id, UpdateHabitRequest request) {
    HabitEntity habit = owned(user, id);
    if (request.title() != null) {
      if (request.title().isBlank()) {
        throw new ApiException(HttpStatus.BAD_REQUEST, "validation");
      }
      habit.setTitle(request.title().trim());
    }
    if (request.activityType() != null) {
      if (request.activityType().isBlank()) {
        throw new ApiException(HttpStatus.BAD_REQUEST, "validation");
      }
      habit.setActivityType(request.activityType().trim());
    }
    if (request.visibility() == Visibility.TEAM
        && habit.getTeamId() == null
        && user.teamId() == null) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "team_required");
    }
    if (request.visibility() != null) {
      habit.setVisibility(request.visibility());
      if (request.visibility() == Visibility.TEAM && habit.getTeamId() == null) {
        habit.setTeamId(user.teamId());
      }
    }
    if (request.targetPerWeek() != null) {
      habit.setTargetPerWeek(request.targetPerWeek());
    }
    if (request.archived() != null) {
      habit.setArchived(request.archived());
    }
    return HabitResponse.full(habits.save(habit));
  }

  @Transactional
  public void delete(AuthenticatedUser user, UUID id) {
    habits.delete(owned(user, id));
  }

  private HabitEntity owned(AuthenticatedUser user, UUID id) {
    HabitEntity habit =
        habits.findById(id).orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "not_found"));
    if (!habit.getOwnerId().equals(user.id())) {
      throw new ApiException(HttpStatus.FORBIDDEN, "forbidden");
    }
    return habit;
  }

  private static boolean matches(
      HabitEntity habit,
      String activityType,
      Boolean archived,
      LocalDate from,
      LocalDate to,
      String q) {
    if (activityType != null && !habit.getActivityType().equalsIgnoreCase(activityType)) {
      return false;
    }
    if (archived != null && habit.isArchived() != archived) {
      return false;
    }
    LocalDate created = habit.getCreatedAt().atZone(ZoneOffset.UTC).toLocalDate();
    if (from != null && created.isBefore(from)) {
      return false;
    }
    if (to != null && created.isAfter(to)) {
      return false;
    }
    return q == null
        || habit.getTitle().toLowerCase(Locale.ROOT).contains(q.toLowerCase(Locale.ROOT));
  }

  private static Boolean archivedFlag(String status) {
    String value = blankToNull(status);
    if (value == null) {
      return null;
    }
    return switch (value.toLowerCase(Locale.ROOT)) {
      case "active" -> false;
      case "archived" -> true;
      default -> throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_status");
    };
  }

  private static String blankToNull(String value) {
    if (value == null || value.isBlank()) {
      return null;
    }
    return value.trim();
  }
}
