package com.teampulse.challenge.web;

import com.teampulse.challenge.challenge.ChallengeService;
import com.teampulse.security.AuthenticatedUser;
import com.teampulse.security.CurrentUser;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/badges")
public class BadgeController {

  private final ChallengeService challenges;

  public BadgeController(ChallengeService challenges) {
    this.challenges = challenges;
  }

  @GetMapping("/me")
  public List<BadgeResponse> mine(@CurrentUser AuthenticatedUser user) {
    return challenges.myBadges(user);
  }
}
