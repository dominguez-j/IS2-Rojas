package com.discordia.bis.configuration.validation;

import com.discordia.bis.configuration.exception.InvalidBucketConfiguration;
import com.discordia.bis.configuration.exception.InvalidOutboxTiming;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;

public record ValidationProperties(
    @NotBlank String pendingBucket,
    @NotBlank String validatedBucket,
    @Min(1) @Max(32) int outboxConcurrency,
    @NotNull Duration outboxLease,
    @NotNull Duration confirmTimeout) {
  public ValidationProperties {
    if (pendingBucket != null && pendingBucket.equals(validatedBucket)) {
      throw new InvalidBucketConfiguration();
    }
    checkOutboxTiming(outboxLease, confirmTimeout);
  }

  public static void checkOutboxTiming(Duration outboxLease, Duration confirmTimeout) {
    if (confirmTimeout == null
        || confirmTimeout.toMillis() < 1
        || outboxLease == null
        || outboxLease.compareTo(confirmTimeout.multipliedBy(2)) <= 0) {
      throw new InvalidOutboxTiming();
    }
  }
}
