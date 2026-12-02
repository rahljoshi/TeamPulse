package com.teampulse.identity.auth;

import com.teampulse.security.TeamPulseSecurityProperties;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

@Component
public class AccessCookieFactory {

  private final TeamPulseSecurityProperties properties;

  public AccessCookieFactory(TeamPulseSecurityProperties properties) {
    this.properties = properties;
  }

  public ResponseCookie access(String token) {
    return base(token).maxAge(properties.getAccessTokenTtl()).build();
  }

  public ResponseCookie clear() {
    return base("").maxAge(0).build();
  }

  private ResponseCookie.ResponseCookieBuilder base(String value) {
    return ResponseCookie.from(properties.getCookieName(), value)
        .httpOnly(true)
        .secure(properties.isCookieSecure())
        .sameSite("Lax")
        .path(properties.getCookiePath());
  }
}
