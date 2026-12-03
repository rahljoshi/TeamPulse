package com.teampulse.identity.auth;

import static org.assertj.core.api.Assertions.assertThat;

import com.nimbusds.jose.crypto.RSASSAVerifier;
import com.nimbusds.jwt.SignedJWT;
import com.teampulse.identity.config.JwtKeyMaterial;
import com.teampulse.security.Role;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Date;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class JwtIssuerTest {

  private final Instant now = Instant.parse("2026-12-02T12:00:00Z");
  private final JwtKeyMaterial keys = TestKeys.generate();
  private final JwtIssuer issuer =
      new JwtIssuer(keys, Clock.fixed(now, ZoneOffset.UTC), Duration.ofMinutes(15));

  @Test
  void signsRoleAndTeam() throws Exception {
    UUID userId = UUID.randomUUID();
    UUID teamId = UUID.randomUUID();

    SignedJWT jwt = SignedJWT.parse(issuer.issue(userId, Role.EMPLOYEE, teamId, "Ada Lovelace"));

    assertThat(jwt.verify(new RSASSAVerifier(keys.publicKey()))).isTrue();
    assertThat(jwt.getHeader().getKeyID()).isEqualTo(JwtKeyMaterial.KEY_ID);
    assertThat(jwt.getJWTClaimsSet().getIssuer()).isEqualTo(JwtIssuer.ISSUER);
    assertThat(jwt.getJWTClaimsSet().getSubject()).isEqualTo(userId.toString());
    assertThat(jwt.getJWTClaimsSet().getStringClaim("role")).isEqualTo("EMPLOYEE");
    assertThat(jwt.getJWTClaimsSet().getStringClaim("teamId")).isEqualTo(teamId.toString());
    assertThat(jwt.getJWTClaimsSet().getStringClaim("name")).isEqualTo("Ada Lovelace");
    assertThat(jwt.getJWTClaimsSet().getExpirationTime())
        .isEqualTo(Date.from(now.plus(Duration.ofMinutes(15))));
  }

  @Test
  void omitsTeamClaimWhenUserHasNoTeam() throws Exception {
    SignedJWT jwt = SignedJWT.parse(issuer.issue(UUID.randomUUID(), Role.ADMIN, null, "Admin"));

    assertThat(jwt.getJWTClaimsSet().getClaim("teamId")).isNull();
  }
}
