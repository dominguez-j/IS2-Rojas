package com.discordia.bis.configuration.google;

import com.discordia.bis.configuration.exception.InvalidAckExtension;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.time.Duration;

public record PubSubProperties(
    @NotBlank @Pattern(regexp = "projects/[^/]+/subscriptions/[^/]+") String subscription,
    @Min(1) @Max(256) int concurrency,
    @Min(1) long maxOutstandingBytes,
    @NotNull Duration maxAckExtension) {
  public PubSubProperties {
    if (maxAckExtension != null && maxAckExtension.compareTo(Duration.ofSeconds(60)) < 0) {
      throw new InvalidAckExtension();
    }
  }
}
