package com.discordia.gateway.identity;

import java.time.Instant;
import java.util.Objects;

/** A short-lived service credential whose value must stay out of diagnostics. */
public record ServiceIdentityToken(String value, Instant expiresAt) {

  public ServiceIdentityToken {
    Objects.requireNonNull(expiresAt, "Service identity expiration is required");
    if (value == null || value.isBlank()) {
      throw new IllegalArgumentException("Service identity token must not be blank");
    }
  }

  @Override
  public String toString() {
    return "ServiceIdentityToken[expiresAt=" + expiresAt + "]";
  }
}
