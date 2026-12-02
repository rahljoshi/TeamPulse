package com.teampulse.identity.seed;

import java.util.UUID;

public final class SeedCatalog {

  public static final UUID TEAM_ALPHA = UUID.fromString("10000000-0000-4000-8000-000000000001");
  public static final UUID TEAM_BETA = UUID.fromString("10000000-0000-4000-8000-000000000002");
  public static final UUID TEAM_TINY = UUID.fromString("10000000-0000-4000-8000-000000000003");

  public static final String ADMIN_EMAIL = "admin@teampulse.local";
  public static final String MANAGER_ALPHA_EMAIL = "manager.alpha@teampulse.local";
  public static final String MANAGER_BETA_EMAIL = "manager.beta@teampulse.local";
  public static final String ALPHA_EMPLOYEE_EMAIL = "alpha1@teampulse.local";

  private SeedCatalog() {}

  public static UUID userId(int n) {
    return UUID.fromString(String.format("00000000-0000-4000-8000-%012d", n));
  }
}
