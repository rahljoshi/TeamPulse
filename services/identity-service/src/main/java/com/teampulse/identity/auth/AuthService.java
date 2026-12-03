package com.teampulse.identity.auth;

import com.teampulse.identity.user.UserEntity;
import com.teampulse.identity.user.UserRepository;
import com.teampulse.identity.user.UserResponse;
import com.teampulse.identity.web.ApiException;
import java.util.Locale;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

@Service
public class AuthService {

  private static final Logger log = LoggerFactory.getLogger(AuthService.class);

  private final UserRepository users;
  private final PasswordEncoder passwordEncoder;
  private final JwtIssuer jwtIssuer;

  public AuthService(UserRepository users, PasswordEncoder passwordEncoder, JwtIssuer jwtIssuer) {
    this.users = users;
    this.passwordEncoder = passwordEncoder;
    this.jwtIssuer = jwtIssuer;
  }

  public LoginResponse login(LoginRequest request) {
    String email = normalize(request.email());
    UserEntity user = users.findByEmail(email).orElseThrow(() -> reject(email));
    if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
      throw reject(email);
    }
    String token =
        jwtIssuer.issue(user.getId(), user.getRole(), user.getTeamId(), user.getDisplayName());
    return new LoginResponse(token, UserResponse.from(user));
  }

  public UserResponse me(UUID userId) {
    return users
        .findById(userId)
        .map(UserResponse::from)
        .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "unauthorized"));
  }

  private ApiException reject(String email) {
    log.warn(
        "{\"event\":\"AuthFailure\",\"reason\":\"bad_credentials\",\"email\":\"{}\"}",
        email.replaceAll("[\\r\\n\"]", ""));
    return new ApiException(HttpStatus.UNAUTHORIZED, "bad_credentials");
  }

  public static String normalize(String email) {
    return email.trim().toLowerCase(Locale.ROOT);
  }
}
