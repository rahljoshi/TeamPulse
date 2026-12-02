package com.teampulse.identity.config;

import com.teampulse.identity.auth.JwtIssuer;
import com.teampulse.security.TeamPulseSecurityProperties;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

@Configuration
public class JwtConfig {

  @Bean
  JwtKeyMaterial jwtKeyMaterial(
      @Value("${IDENTITY_JWT_PRIVATE_KEY_PEM:}") String pem,
      @Value("${teampulse.security.private-key-location:}") String location,
      ResourceLoader loader)
      throws IOException {
    String fromLocation = "";
    if (location != null && !location.isBlank()) {
      Resource resource = loader.getResource(location);
      if (!resource.exists()) {
        throw new IllegalStateException("JWT private key location does not exist: " + location);
      }
      fromLocation = resource.getContentAsString(StandardCharsets.UTF_8);
    }
    return JwtKeyMaterial.loadConfigured(pem, fromLocation);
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
