package com.teampulse.identity.config;

import com.teampulse.identity.auth.JwtIssuer;
import com.teampulse.security.TeamPulseSecurityProperties;
import java.time.Clock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

@Configuration
public class JwtConfig {

  private static final Logger log = LoggerFactory.getLogger(JwtConfig.class);

  @Bean
  JwtKeyMaterial jwtKeyMaterial(@Value("${IDENTITY_JWT_PRIVATE_KEY_PEM:}") String pem) {
    if (pem == null || pem.isBlank()) {
      log.warn("IDENTITY_JWT_PRIVATE_KEY_PEM is unset; using an ephemeral RSA key");
      return JwtKeyMaterial.ephemeral();
    }
    return JwtKeyMaterial.fromPrivatePem(pem);
  }

  @Bean
  JwtDecoder jwtDecoder(JwtKeyMaterial keys) {
    return NimbusJwtDecoder.withPublicKey(keys.publicKey()).build();
  }

  @Bean
  Clock clock() {
    return Clock.systemUTC();
  }

  @Bean
  JwtIssuer jwtIssuer(JwtKeyMaterial keys, Clock clock, TeamPulseSecurityProperties properties) {
    return new JwtIssuer(keys, clock, properties.getAccessTokenTtl());
  }

  @Bean
  PasswordEncoder passwordEncoder() {
    return new BCryptPasswordEncoder();
  }
}
