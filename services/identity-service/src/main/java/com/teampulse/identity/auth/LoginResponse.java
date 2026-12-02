package com.teampulse.identity.auth;

import com.teampulse.identity.user.UserResponse;

public record LoginResponse(String token, UserResponse user) {}
