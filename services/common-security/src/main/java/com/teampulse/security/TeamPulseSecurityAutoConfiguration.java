package com.teampulse.security;

import java.security.interfaces.RSAPublicKey;
import java.util.List;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@AutoConfiguration
@ConditionalOnWebApplication
@EnableConfigurationProperties(TeamPulseSecurityProperties.class)
public class TeamPulseSecurityAutoConfiguration {

  @Bean
  @ConditionalOnMissingBean(JwtDecoder.class)
  JwtDecoder jwtDecoder(TeamPulseSecurityProperties properties) {
    if (properties.getPublicKeyPem() != null && !properties.getPublicKeyPem().isBlank()) {
      RSAPublicKey key = PemKeys.parsePublicKey(properties.getPublicKeyPem());
      return NimbusJwtDecoder.withPublicKey(key).build();
    }
    if (properties.getJwksUri() != null && !properties.getJwksUri().isBlank()) {
      return NimbusJwtDecoder.withJwkSetUri(properties.getJwksUri()).build();
    }
    throw new IllegalStateException(
        "Set teampulse.security.public-key-pem or teampulse.security.jwks-uri, or declare a JwtDecoder bean");
  }

  @Bean
  CurrentUserArgumentResolver currentUserArgumentResolver() {
    return new CurrentUserArgumentResolver();
  }

  @Bean
  WebMvcConfigurer currentUserWebMvcConfigurer(CurrentUserArgumentResolver resolver) {
    return new WebMvcConfigurer() {
      @Override
      public void addArgumentResolvers(List<HandlerMethodArgumentResolver> resolvers) {
        resolvers.add(resolver);
      }
    };
  }
}
