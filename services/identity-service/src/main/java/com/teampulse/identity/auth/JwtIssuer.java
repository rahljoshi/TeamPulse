package com.teampulse.identity.auth;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.teampulse.identity.config.JwtKeyMaterial;
import com.teampulse.security.Role;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;

public final class JwtIssuer {

  public static final String ISSUER = "teampulse-identity";

  private final JwtKeyMaterial keys;
  private final Clock clock;
  private final Duration ttl;

  public JwtIssuer(JwtKeyMaterial keys, Clock clock, Duration ttl) {
    this.keys = keys;
    this.clock = clock;
    this.ttl = ttl;
  }

  public String issue(UUID userId, Role role, UUID teamId, String displayName) {
    Instant now = clock.instant();
    JWTClaimsSet.Builder claims =
        new JWTClaimsSet.Builder()
            .issuer(ISSUER)
            .subject(userId.toString())
            .claim("role", role.name())
            .claim("name", displayName)
            .issueTime(Date.from(now))
            .expirationTime(Date.from(now.plus(ttl)));
    if (teamId != null) {
      claims.claim("teamId", teamId.toString());
    }
    try {
      SignedJWT jwt =
          new SignedJWT(
              new JWSHeader.Builder(JWSAlgorithm.RS256)
                  .keyID(JwtKeyMaterial.KEY_ID)
                  .type(JOSEObjectType.JWT)
                  .build(),
              claims.build());
      jwt.sign(new RSASSASigner(keys.privateKey()));
      return jwt.serialize();
    } catch (JOSEException ex) {
      throw new IllegalStateException("Could not sign JWT", ex);
    }
  }
}
