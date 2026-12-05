package com.discordia.user.application.model;

import java.time.Duration;
import java.util.Objects;
import java.util.UUID;

/** Mensaje inmutable y reclamo de publicación. El token no cambia la identidad del mensaje. */
public record AvatarPublication(
    UUID eventId,
    UUID token,
    String eventType,
    String exchange,
    String routingKey,
    String payload,
    int failures) {
  public AvatarPublication {
    Objects.requireNonNull(eventId);
    Objects.requireNonNull(token);
    if (eventType == null
        || exchange == null
        || routingKey == null
        || payload == null
        || failures < 0) throw new IllegalArgumentException("Invalid avatar publication");
  }

  /** Calcula espera acotada sin desbordar tras una caída prolongada. */
  public Duration retryDelay(Duration initial, Duration maximum) {
    long multiplier = 1L << Math.min(failures, 30);
    long initialMillis = initial.toMillis();
    return Duration.ofMillis(
        initialMillis > maximum.toMillis() / multiplier
            ? maximum.toMillis()
            : Math.min(maximum.toMillis(), initialMillis * multiplier));
  }
}
