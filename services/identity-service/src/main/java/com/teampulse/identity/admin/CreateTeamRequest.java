package com.teampulse.identity.admin;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.UUID;

public record CreateTeamRequest(@NotBlank @Size(max = 120) String name, UUID managerId) {}
