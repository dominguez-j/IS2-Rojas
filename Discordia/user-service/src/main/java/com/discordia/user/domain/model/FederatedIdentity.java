package com.discordia.user.domain.model;

import com.discordia.user.domain.exception.InvalidFederatedIdentityException;
import com.discordia.user.domain.model.valueObject.Provider;
import com.discordia.user.domain.model.valueObject.Username;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import java.util.UUID;

public record FederatedIdentity(
    UUID identityId,
    Username username,
    Provider provider,
    String providerSubject,
    String email,
    Instant createdAt,
    Instant updatedAt) {

  public FederatedIdentity {
    Objects.requireNonNull(identityId, "identityId cannot be null");
    Objects.requireNonNull(username, "username cannot be null");
    Objects.requireNonNull(provider, "provider cannot be null");
    if (providerSubject == null || providerSubject.isBlank()) {
      throw new InvalidFederatedIdentityException("provider subject must not be blank");
    }
    if (email == null || email.isBlank()) {
      throw new InvalidFederatedIdentityException("email must not be blank");
    }
    if (createdAt == null) {
      throw new InvalidFederatedIdentityException("createdAt must not be null");
    }
  }

  public static FederatedIdentity link(
      Username username, Provider provider, String providerSubject, String email) {
    return new FederatedIdentity(
        UUID.randomUUID(),
        username,
        provider,
        providerSubject,
        email,
        Instant.now().truncatedTo(ChronoUnit.MICROS),
        null);
  }
}
