package com.discordia.server.application.service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;

/** Calendar window shared by all SS replicas, independent of retry or startup time. */
public final class PushPermissionGenerationWindow {
  public static final String ZONE = "America/Argentina/Buenos_Aires";
  private static final LocalTime ADVANCE_AT = LocalTime.of(3, 0);

  private PushPermissionGenerationWindow() {}

  public static LocalDate latest(Instant now) {
    var local = now.atZone(ZoneId.of(ZONE));
    return local.toLocalTime().isBefore(ADVANCE_AT)
        ? local.toLocalDate().minusDays(1)
        : local.toLocalDate();
  }
}
