package com.teampulse.habit.seed;

import java.util.UUID;

public final class SeedIds {

  public static final UUID TEAM_ALPHA = UUID.fromString("10000000-0000-4000-8000-000000000001");
  public static final UUID TEAM_BETA = UUID.fromString("10000000-0000-4000-8000-000000000002");

  public static final UUID ADMIN = userId(1);
  public static final UUID MANAGER_ALPHA = userId(2);
  public static final UUID ALPHA1 = userId(11);
  public static final UUID ALPHA2 = userId(12);
  public static final UUID BETA1 = userId(21);

  public static final UUID MORNING_RUN = habitId(1);
  public static final UUID TEAM_STRETCH = habitId(2);
  public static final UUID SECRET_JOURNAL = habitId(3);
  public static final UUID ALPHA_WALK = habitId(4);
  public static final UUID MANAGER_NOTES = habitId(5);
  public static final UUID OLD_CYCLE = habitId(6);
  public static final UUID BETA_HIKE = habitId(7);

  private SeedIds() {}

  public static UUID userId(int n) {
    return UUID.fromString(String.format("00000000-0000-4000-8000-%012d", n));
  }

  public static UUID habitId(int n) {
    return UUID.fromString(String.format("20000000-0000-4000-8000-%012d", n));
  }
}
