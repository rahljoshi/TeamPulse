package com.teampulse.identity.auth;

import com.teampulse.identity.user.UserResponse;
import com.teampulse.security.AuthenticatedUser;
import com.teampulse.security.CurrentUser;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class AuthController {

  private final AuthService authService;
  private final AccessCookieFactory cookies;

  public AuthController(AuthService authService, AccessCookieFactory cookies) {
    this.authService = authService;
    this.cookies = cookies;
  }

  @PostMapping("/auth/login")
  public ResponseEntity<LoginResponse> login(@Valid @RequestBody LoginRequest request) {
    LoginResponse body = authService.login(request);
    return ResponseEntity.ok()
        .header(HttpHeaders.SET_COOKIE, cookies.access(body.token()).toString())
        .body(body);
  }

  @PostMapping("/auth/logout")
  public ResponseEntity<Void> logout() {
    return ResponseEntity.noContent()
        .header(HttpHeaders.SET_COOKIE, cookies.clear().toString())
        .build();
  }

  @GetMapping("/auth/me")
  public UserResponse me(@CurrentUser AuthenticatedUser current) {
    return authService.me(current.id());
  }
}
