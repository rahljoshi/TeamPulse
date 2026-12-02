package com.teampulse.habit.habit;

import com.teampulse.security.AuthenticatedUser;
import com.teampulse.security.CurrentUser;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/habits")
public class HabitController {

  private final HabitService habits;

  public HabitController(HabitService habits) {
    this.habits = habits;
  }

  @GetMapping
  public List<HabitResponse> list(
      @CurrentUser AuthenticatedUser user,
      @RequestParam(required = false) String activityType,
      @RequestParam(required = false) String status,
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
      @RequestParam(required = false) String q) {
    return habits.list(user, activityType, status, from, to, q);
  }

  @GetMapping("/{id}")
  public HabitResponse get(@CurrentUser AuthenticatedUser user, @PathVariable UUID id) {
    return habits.get(user, id);
  }

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  public HabitResponse create(
      @CurrentUser AuthenticatedUser user, @Valid @RequestBody CreateHabitRequest request) {
    return habits.create(user, request);
  }

  @PatchMapping("/{id}")
  public HabitResponse update(
      @CurrentUser AuthenticatedUser user,
      @PathVariable UUID id,
      @Valid @RequestBody UpdateHabitRequest request) {
    return habits.update(user, id, request);
  }

  @DeleteMapping("/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void delete(@CurrentUser AuthenticatedUser user, @PathVariable UUID id) {
    habits.delete(user, id);
  }
}
