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
    List<HabitEntity> visible = visibleHabits(user, query);
    return visible.stream()
        .filter(
            habit ->
                habit.getVisibility() != Visibility.PRIVATE || habit.getOwnerId().equals(user.id()))
        .filter(habit -> matches(habit, activity, archived, from, to))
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

  @Transactional(readOnly = true)
  public HabitResponse get(AuthenticatedUser user, UUID id) {
    HabitEntity habit = visible(user, id);
    return habit.getOwnerId().equals(user.id())
        ? HabitResponse.full(habit)
        : HabitResponse.titleOnly(habit);
  }

  @Transactional
  public HabitResponse update(AuthenticatedUser user, UUID id, UpdateHabitRequest request) {
    HabitEntity habit = writable(user, id);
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
    habits.delete(writable(user, id));
  }

  private List<HabitEntity> visibleHabits(AuthenticatedUser user, String query) {
    if (query == null) {
      return user.teamId() == null
          ? habits.findByOwnerIdOrderByCreatedAtAsc(user.id())
          : habits.findVisible(user.id(), user.teamId());
    }
    return habits.findVisibleMatching(user.id(), user.teamId(), likePattern(query));
  }

  private HabitEntity visible(AuthenticatedUser user, UUID id) {
    HabitEntity habit = habits.findById(id).orElseThrow(HabitService::notFound);
    if (!canSee(user, habit)) {
      throw notFound();
    }
    return habit;
  }

  private HabitEntity writable(AuthenticatedUser user, UUID id) {
    HabitEntity habit = visible(user, id);
    if (!habit.getOwnerId().equals(user.id())) {
      throw new ApiException(HttpStatus.FORBIDDEN, "forbidden");
    }
    return habit;
  }

  private static boolean canSee(AuthenticatedUser user, HabitEntity habit) {
    if (habit.getOwnerId().equals(user.id())) {
      return true;
    }
    return habit.getVisibility() == Visibility.TEAM
        && user.teamId() != null
        && user.teamId().equals(habit.getTeamId());
  }

  private static ApiException notFound() {
    return new ApiException(HttpStatus.NOT_FOUND, "not_found");
  }

  static String likePattern(String q) {
    StringBuilder escaped = new StringBuilder();
    for (int i = 0; i < q.length(); i++) {
      char c = q.charAt(i);
      if (c == '!' || c == '\\' || c == '%' || c == '_') {
        escaped.append('!');
      }
      escaped.append(Character.toLowerCase(c));
    }
    return "%" + escaped + "%";
  }

  private static boolean matches(
      HabitEntity habit, String activityType, Boolean archived, LocalDate from, LocalDate to) {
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
    return to == null || !created.isAfter(to);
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
