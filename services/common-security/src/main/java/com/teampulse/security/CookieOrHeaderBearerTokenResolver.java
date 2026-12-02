package com.teampulse.security;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.oauth2.server.resource.web.BearerTokenResolver;
import org.springframework.security.oauth2.server.resource.web.DefaultBearerTokenResolver;

public final class CookieOrHeaderBearerTokenResolver implements BearerTokenResolver {

  private final BearerTokenResolver header = new DefaultBearerTokenResolver();
  private final String cookieName;

  public CookieOrHeaderBearerTokenResolver(String cookieName) {
    this.cookieName = cookieName;
  }

  @Override
  public String resolve(HttpServletRequest request) {
    String fromHeader = header.resolve(request);
    if (fromHeader != null && !fromHeader.isBlank()) {
      return fromHeader;
    }
    Cookie[] cookies = request.getCookies();
    if (cookies == null) {
      return null;
    }
    for (Cookie cookie : cookies) {
      if (cookieName.equals(cookie.getName())
          && cookie.getValue() != null
          && !cookie.getValue().isBlank()) {
        return cookie.getValue();
      }
    }
    return null;
  }
}
