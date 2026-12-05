package com.discordia.user.configuration.secrets;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "avatar")
public record AvatarConfigProperties(
    Duration confirmationGrace,
    String eventsExchange,
    String commandsExchange,
    String deadLetterExchange,
    String validationQueue,
    String validationRoutingKey,
    String cleanupRoutingKey,
    Boolean listenerEnabled,
    Boolean expirationEnabled,
    Long expirationPollMs,
    String defaultFallbackColor,
    String deletionQueue,
    String deletionRoutingKey,
    Duration deletionRetryInterval,
    Long deletionPollMs,
    Boolean deletionRetryEnabled,
    Boolean thumbnailEnabled,
    String thumbnailQueue,
    String thumbnailRoutingKey,
    Publication publication,
    Signing signing) {
  @org.springframework.boot.context.properties.bind.ConstructorBinding
  public AvatarConfigProperties {}

  /** Constructor compatible con la configuración existente. */
  public AvatarConfigProperties(
      Duration confirmationGrace,
      String eventsExchange,
      String commandsExchange,
      String deadLetterExchange,
      String validationQueue,
      String validationRoutingKey,
      String cleanupRoutingKey,
      Boolean listenerEnabled,
      Boolean expirationEnabled,
      Long expirationPollMs,
      String defaultFallbackColor,
      String deletionQueue,
      String deletionRoutingKey,
      Duration deletionRetryInterval,
      Long deletionPollMs,
      Boolean deletionRetryEnabled) {
    this(
        confirmationGrace,
        eventsExchange,
        commandsExchange,
        deadLetterExchange,
        validationQueue,
        validationRoutingKey,
        cleanupRoutingKey,
        listenerEnabled,
        expirationEnabled,
        expirationPollMs,
        defaultFallbackColor,
        deletionQueue,
        deletionRoutingKey,
        deletionRetryInterval,
        deletionPollMs,
        deletionRetryEnabled,
        null,
        null,
        null,
        null,
        null);
  }

  public record Publication(
      Long pollMs,
      Integer concurrency,
      Duration lease,
      Duration confirmTimeout,
      Duration initialBackoff,
      Duration maximumBackoff,
      Integer alertThreshold,
      Boolean enabled,
      Long shutdownWaitSeconds) {}

  public record Signing(Long ttlSeconds, Long deletionSafetySeconds) {}
}
