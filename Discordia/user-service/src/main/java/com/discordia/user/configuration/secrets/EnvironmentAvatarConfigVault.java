package com.discordia.user.configuration.secrets;

import static com.discordia.user.domain.contract.AvatarContractVault.*;

import com.discordia.user.configuration.avatar.GcsProperties;
import java.time.Duration;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
public final class EnvironmentAvatarConfigVault implements AvatarConfigVault {
  private final GcsProperties gcs;
  private final AvatarConfigProperties properties;

  @Override
  public boolean outboxEnabled() {
    return properties.publication() == null
        || !Boolean.FALSE.equals(properties.publication().enabled());
  }

  @Override
  public long outboxPollMs() {
    return positive(
        properties.publication() == null ? null : properties.publication().pollMs(), 1000);
  }

  @Override
  public int outboxConcurrency() {
    return (int)
        positive(
            properties.publication() == null || properties.publication().concurrency() == null
                ? null
                : properties.publication().concurrency().longValue(),
            2);
  }

  @Override
  public Duration outboxLease() {
    return positiveDuration(
        properties.publication() == null ? null : properties.publication().lease(),
        Duration.ofMinutes(2));
  }

  @Override
  public Duration outboxConfirmTimeout() {
    return positiveDuration(
        properties.publication() == null ? null : properties.publication().confirmTimeout(),
        Duration.ofSeconds(5));
  }

  @Override
  public Duration outboxInitialBackoff() {
    return positiveDuration(
        properties.publication() == null ? null : properties.publication().initialBackoff(),
        Duration.ofSeconds(10));
  }

  @Override
  public Duration outboxMaximumBackoff() {
    return positiveDuration(
        properties.publication() == null ? null : properties.publication().maximumBackoff(),
        Duration.ofMinutes(5));
  }

  @Override
  public int outboxAlertThreshold() {
    return (int)
        positive(
            properties.publication() == null || properties.publication().alertThreshold() == null
                ? null
                : properties.publication().alertThreshold().longValue(),
            5);
  }

  @Override
  public long outboxShutdownWaitSeconds() {
    return positive(
        properties.publication() == null ? null : properties.publication().shutdownWaitSeconds(),
        15);
  }

  @Override
  public long signedUrlTtlSeconds() {
    return positive(properties.signing() == null ? null : properties.signing().ttlSeconds(), 300);
  }

  @Override
  public long deletionSafetySeconds() {
    return positive(
        properties.signing() == null ? null : properties.signing().deletionSafetySeconds(), 60);
  }

  private static long positive(Long value, long fallback) {
    if (value == null) return fallback;
    if (value <= 0) throw new IllegalArgumentException("Avatar configuration must be positive");
    return value;
  }

  private static Duration positiveDuration(Duration value, Duration fallback) {
    if (value == null) return fallback;
    if (value.toMillis() < 1)
      throw new IllegalArgumentException("Avatar duration must be positive");
    return value;
  }

  @Override
  public String pendingBucket() {
    return gcs.pendingBucket();
  }

  @Override
  public String validatedBucket() {
    return gcs.validatedBucket();
  }

  @Override
  public String signerServiceAccount() {
    return gcs.signerServiceAccount();
  }

  @Override
  public Duration confirmationGrace() {
    Duration grace = properties.confirmationGrace();
    if (grace == null) return Duration.ofHours(24);
    if (grace.isZero() || grace.isNegative())
      throw new IllegalArgumentException("Invalid avatar confirmation grace");
    return grace;
  }

  @Override
  public String eventsExchange() {
    return configured(properties.eventsExchange(), EVENTS_EXCHANGE);
  }

  @Override
  public String commandsExchange() {
    return configured(properties.commandsExchange(), COMMANDS_EXCHANGE);
  }

  @Override
  public String deadLetterExchange() {
    return configured(properties.deadLetterExchange(), DEAD_LETTER_EXCHANGE);
  }

  @Override
  public String validationQueue() {
    return configured(properties.validationQueue(), "users.avatar.validation.v1");
  }

  @Override
  public String validationRoutingKey() {
    return configured(properties.validationRoutingKey(), VALIDATION_ROUTING);
  }

  @Override
  public String cleanupRoutingKey() {
    return configured(properties.cleanupRoutingKey(), DELETION_ROUTING);
  }

  @Override
  public String defaultFallbackColor() {
    return configured(properties.defaultFallbackColor(), "#5865F2");
  }

  @Override
  public boolean listenerEnabled() {
    return properties.listenerEnabled() == null || properties.listenerEnabled();
  }

  @Override
  public boolean expirationEnabled() {
    return properties.expirationEnabled() == null || properties.expirationEnabled();
  }

  @Override
  public long expirationPollMs() {
    Long interval = properties.expirationPollMs();
    if (interval == null) return 60_000;
    if (interval <= 0) throw new IllegalArgumentException("Invalid avatar expiration interval");
    return interval;
  }

  private static String configured(String value, String fallback) {
    return value == null || value.isBlank() ? fallback : value;
  }

  @Override
  public String deletionQueue() {
    return configured(properties.deletionQueue(), "users.avatar.deletion.v2");
  }

  @Override
  public String deletionRoutingKey() {
    return configured(properties.deletionRoutingKey(), COMPLETION_ROUTING);
  }

  @Override
  public Duration deletionRetryInterval() {
    Duration interval = properties.deletionRetryInterval();
    if (interval == null) return Duration.ofHours(24);
    if (interval.isZero() || interval.isNegative())
      throw new IllegalArgumentException("Invalid avatar deletion retry interval");
    return interval;
  }

  @Override
  public long deletionPollMs() {
    Long interval = properties.deletionPollMs();
    if (interval == null) return 60_000;
    if (interval <= 0) throw new IllegalArgumentException("Invalid avatar deletion poll interval");
    return interval;
  }

  @Override
  public boolean deletionRetryEnabled() {
    return properties.deletionRetryEnabled() == null || properties.deletionRetryEnabled();
  }

  @Override
  public String thumbnailQueue() {
    return configured(properties.thumbnailQueue(), "users.avatar.thumbnail.v1");
  }

  @Override
  public String thumbnailRoutingKey() {
    return configured(properties.thumbnailRoutingKey(), THUMBNAIL_ROUTING);
  }

  @Override
  public boolean thumbnailEnabled() {
    return Boolean.TRUE.equals(properties.thumbnailEnabled());
  }
}
