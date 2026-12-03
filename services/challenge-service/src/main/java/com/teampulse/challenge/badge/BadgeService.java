package com.teampulse.challenge.badge;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class BadgeService {

  private static final Logger log = LoggerFactory.getLogger(BadgeService.class);

  private final BadgeRepository badges;
  private final UserBadgeRepository userBadges;
  private final TransactionTemplate transactions;
  private final ObjectMapper json;

  public BadgeService(
      BadgeRepository badges,
      UserBadgeRepository userBadges,
      TransactionTemplate transactions,
      ObjectMapper json) {
    this.badges = badges;
    this.userBadges = userBadges;
    this.transactions = transactions;
    this.json = json;
  }

  public void apply(String body) {
    Award award = parse(body);
    BadgeEntity badge = badges.findByCode(award.badgeCode()).orElse(null);
    if (badge == null) {
      log.info(
          "{\"event\":\"BadgeIgnored\",\"reason\":\"unknown_code\",\"userId\":\"{}\",\"badgeCode\":\"{}\"}",
          award.userId(),
          award.badgeCode());
      return;
    }
    if (userBadges.existsById(new UserBadgeKey(award.userId(), badge.getId()))) {
      return;
    }
    try {
      transactions.executeWithoutResult(
          status ->
              userBadges.saveAndFlush(
                  new UserBadgeEntity(award.userId(), badge.getId(), award.awardedAt())));
    } catch (RuntimeException ex) {
      if (!uniqueViolation(ex)) {
        throw ex;
      }
    }
  }

  private Award parse(String body) {
    try {
      JsonNode root = json.readTree(body);
      JsonNode detail = root.get("detail");
      if (detail == null) {
        detail = root;
      }
      if (detail.isTextual()) {
        detail = json.readTree(detail.asText());
      }
      JsonNode user = detail.get("userId");
      JsonNode code = detail.get("badgeCode");
      JsonNode awardedAt = detail.get("awardedAt");
      if (user == null || code == null || awardedAt == null || code.asText().isBlank()) {
        throw new IllegalArgumentException("malformed badge message");
      }
      return new Award(
          UUID.fromString(user.asText()), code.asText(), Instant.parse(awardedAt.asText()));
    } catch (IllegalArgumentException ex) {
      throw ex;
    } catch (RuntimeException ex) {
      throw new IllegalArgumentException("malformed badge message", ex);
    } catch (Exception ex) {
      throw new IllegalArgumentException("malformed badge message", ex);
    }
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

  private record Award(UUID userId, String badgeCode, Instant awardedAt) {}
}
