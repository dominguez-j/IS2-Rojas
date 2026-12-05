package com.discordia.user.domain.model;

import com.discordia.user.domain.model.valueObject.Username;
import java.time.Instant;
import java.util.UUID;

public record PasswordRecovery(
    UUID recoveryId,
    Username username,
    String tokenHash,
    Instant createdAt,
    Instant expiresAt,
    Instant usedAt) {

  public boolean isUsableAt(Instant now) {
    return usedAt == null && now.isBefore(expiresAt);
  }

  public PasswordRecovery markUsed(Instant now) {
    return new PasswordRecovery(recoveryId, username, tokenHash, createdAt, expiresAt, now);
  }
}
