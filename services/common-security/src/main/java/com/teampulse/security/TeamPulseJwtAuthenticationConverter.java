package com.teampulse.security;

import java.util.List;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

public final class TeamPulseJwtAuthenticationConverter
    implements Converter<Jwt, AbstractAuthenticationToken> {

  @Override
  public AbstractAuthenticationToken convert(Jwt jwt) {
    String roleName = jwt.getClaimAsString("role");
    if (roleName == null || roleName.isBlank()) {
      throw new InvalidBearerTokenException("missing role");
    }
    try {
      Role.valueOf(roleName);
    } catch (IllegalArgumentException ex) {
      throw new InvalidBearerTokenException("unknown role");
    }
    return new JwtAuthenticationToken(jwt, List.of(new SimpleGrantedAuthority("ROLE_" + roleName)));
  }
}
