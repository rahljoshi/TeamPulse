package com.teampulse.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

class TeamPulseJwtAuthenticationConverterTest {

  private final TeamPulseJwtAuthenticationConverter converter =
      new TeamPulseJwtAuthenticationConverter();

  @Test
  void mapsRoleClaimToAuthority() {
    UUID userId = UUID.randomUUID();
    UUID teamId = UUID.randomUUID();
    Jwt jwt =
        Jwt.withTokenValue("token")
            .header("alg", "none")
            .subject(userId.toString())
            .claim("role", "MANAGER")
            .claim("teamId", teamId.toString())
            .issuedAt(Instant.now())
            .expiresAt(Instant.now().plusSeconds(60))
            .build();

    JwtAuthenticationToken authentication = (JwtAuthenticationToken) converter.convert(jwt);

    assertThat(authentication.getAuthorities())
        .extracting(authority -> authority.getAuthority())
        .containsExactly("ROLE_MANAGER");
  }

  @Test
  void rejectsUnknownRole() {
    Jwt jwt =
        Jwt.withTokenValue("token")
            .header("alg", "none")
            .subject(UUID.randomUUID().toString())
            .claim("role", "INTERN")
            .issuedAt(Instant.now())
            .expiresAt(Instant.now().plusSeconds(60))
            .build();

    assertThatThrownBy(() -> converter.convert(jwt))
        .isInstanceOf(InvalidBearerTokenException.class);
  }
}
