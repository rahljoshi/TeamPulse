package com.teampulse.identity;

import static org.assertj.core.api.Assertions.assertThat;

import com.teampulse.identity.user.UserRepository;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest
@Testcontainers
class IdentityNoSeedTest {

  @Container
  static final PostgreSQLContainer<?> POSTGRES =
      new PostgreSQLContainer<>("postgres:16-alpine")
          .withUsername("teampulse")
          .withDatabaseName("teampulse");

  @DynamicPropertySource
  static void datasource(DynamicPropertyRegistry registry) {
    registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
    registry.add("spring.datasource.username", POSTGRES::getUsername);
    registry.add("spring.datasource.password", POSTGRES::getPassword);
    registry.add("IDENTITY_JWT_PRIVATE_KEY_PEM", IdentityNoSeedTest::devPem);
  }

  @Autowired private UserRepository users;

  @Test
  void defaultProfileDoesNotLoadSeedUsers() {
    assertThat(users.findAll()).isEmpty();
  }

  private static String devPem() {
    try (var pem = IdentityNoSeedTest.class.getResourceAsStream("/dev/identity-jwt-private.pem")) {
      return new String(pem.readAllBytes(), StandardCharsets.UTF_8);
    } catch (Exception ex) {
      throw new IllegalStateException(ex);
    }
  }
}
