package com.teampulse.security;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

class CookieOrHeaderBearerTokenResolverTest {

  private final CookieOrHeaderBearerTokenResolver resolver =
      new CookieOrHeaderBearerTokenResolver("tp_access");

  @Test
  void readsBearerHeaderBeforeCookie() {
    MockHttpServletRequest request = new MockHttpServletRequest();
    request.addHeader("Authorization", "Bearer header-token");
    request.setCookies(new Cookie("tp_access", "cookie-token"));

    assertThat(resolver.resolve(request)).isEqualTo("header-token");
  }

  @Test
  void readsCookieWhenHeaderIsAbsent() {
    MockHttpServletRequest request = new MockHttpServletRequest();
    request.setCookies(new Cookie("tp_access", "cookie-token"));

    assertThat(resolver.resolve(request)).isEqualTo("cookie-token");
  }
}
