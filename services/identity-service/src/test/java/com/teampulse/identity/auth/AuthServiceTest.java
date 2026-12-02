package com.teampulse.identity.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import com.teampulse.identity.config.JwtKeyMaterial;
import com.teampulse.identity.user.UserEntity;
import com.teampulse.identity.user.UserRepository;
import com.teampulse.identity.web.ApiException;
import com.teampulse.security.Role;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

@ExtendWith({MockitoExtension.class, OutputCaptureExtension.class})
class AuthServiceTest {

  @Mock private UserRepository users;

  private final PasswordEncoder encoder = new BCryptPasswordEncoder();
  private AuthService service;

  @BeforeEach
  void setUp() {
    JwtIssuer issuer =
        new JwtIssuer(JwtKeyMaterial.ephemeral(), Clock.systemUTC(), Duration.ofMinutes(15));
    service = new AuthService(users, encoder, issuer);
  }

  @Test
  void unknownEmailIsAnAuthFailure(CapturedOutput output) {
    when(users.findByEmail("missing@teampulse.local")).thenReturn(Optional.empty());

    assertThatThrownBy(
            () -> service.login(new LoginRequest("missing@teampulse.local", "teampulse-dev")))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).error())
        .isEqualTo("bad_credentials");
    assertThat(output).contains("\"event\":\"AuthFailure\"");
  }

  @Test
  void wrongPasswordIsAnAuthFailure(CapturedOutput output) {
    UserEntity user =
        new UserEntity(
            UUID.randomUUID(),
            "alpha1@teampulse.local",
            encoder.encode("teampulse-dev"),
            "Alpha 1",
            Role.EMPLOYEE,
            UUID.randomUUID(),
            Instant.now());
    when(users.findByEmail("alpha1@teampulse.local")).thenReturn(Optional.of(user));

    assertThatThrownBy(
            () -> service.login(new LoginRequest("alpha1@teampulse.local", "not-the-password")))
        .isInstanceOf(ApiException.class);
    assertThat(output).contains("\"event\":\"AuthFailure\"");
    assertThat(output).doesNotContain("not-the-password");
  }
}
