package com.teampulse.insight.web;

import com.teampulse.insight.insight.InsightService;
import com.teampulse.insight.insight.InsightService.AggregateInsight;
import com.teampulse.insight.insight.InsightService.PersonalInsight;
import com.teampulse.security.AuthenticatedUser;
import com.teampulse.security.CurrentUser;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/insights")
public class InsightController {

  private final InsightService insights;

  public InsightController(InsightService insights) {
    this.insights = insights;
  }

  @GetMapping("/me")
  public PersonalInsight me(
      @CurrentUser AuthenticatedUser user,
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
    return insights.me(user, from, to);
  }

  @GetMapping("/team/{teamId}")
  public AggregateInsight team(
      @CurrentUser AuthenticatedUser user,
      @PathVariable UUID teamId,
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
      @RequestParam(required = false) String activityType) {
    return insights.team(user, teamId, from, to, activityType);
  }

  @GetMapping("/org")
  public AggregateInsight org(
      @CurrentUser AuthenticatedUser user,
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
      @RequestParam(required = false) String activityType) {
    return insights.org(user, from, to, activityType);
  }
}
