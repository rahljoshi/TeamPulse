package com.teampulse.tracking.event;

import com.fasterxml.jackson.databind.JsonNode;
import com.teampulse.security.AuthenticatedUser;
import com.teampulse.security.CurrentUser;
import java.time.LocalDate;
import java.util.List;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/events")
public class EventController {

  private final EventService events;

  public EventController(EventService events) {
    this.events = events;
  }

  @PostMapping
  public ResponseEntity<EventResponse> record(
      @CurrentUser AuthenticatedUser user,
      @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
      @RequestBody JsonNode body) {
    EventService.RecordResult result = events.record(user, idempotencyKey, body);
    HttpStatus status = result.created() ? HttpStatus.CREATED : HttpStatus.OK;
    return ResponseEntity.status(status).body(result.event());
  }

  @GetMapping("/me")
  public List<EventResponse> mine(
      @CurrentUser AuthenticatedUser user,
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
      @RequestParam(required = false) String activityType) {
    return events.listMine(user, from, to, activityType);
  }
}
