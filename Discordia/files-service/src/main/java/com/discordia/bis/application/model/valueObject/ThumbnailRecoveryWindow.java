package com.discordia.bis.application.model.valueObject;

import com.discordia.bis.application.exception.InvalidTaskParameters;
import java.time.Duration;
import java.time.Instant;

/** Identidad durable de un intervalo UTC; todas las instancias usan el reloj de PostgreSQL. */
public record ThumbnailRecoveryWindow(Instant startsAt) {
  public ThumbnailRecoveryWindow {
    if (startsAt == null) throw new InvalidTaskParameters();
  }

  public static ThumbnailRecoveryWindow containing(Instant now, Duration interval) {
    if (now == null || interval == null || interval.toSeconds() < 1)
      throw new InvalidTaskParameters();
    long seconds = interval.toSeconds();
    return new ThumbnailRecoveryWindow(
        Instant.ofEpochSecond(Math.floorDiv(now.getEpochSecond(), seconds) * seconds));
  }

  public String taskKey() {
    return "recover-missing-thumbnail:" + startsAt;
  }
}
