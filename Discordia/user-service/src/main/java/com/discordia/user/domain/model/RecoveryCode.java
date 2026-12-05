package com.discordia.user.domain.model;

import com.discordia.user.domain.model.valueObject.Username;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** Código de recuperación de un solo uso del segundo factor. Solo se guarda su hash. */
public record RecoveryCode(
    UUID codeId, Username username, String codeHash, Instant createdAt, Instant usedAt) {

  public RecoveryCode {
    Objects.requireNonNull(codeId, "codeId cannot be null");
    Objects.requireNonNull(username, "username cannot be null");
    Objects.requireNonNull(createdAt, "createdAt cannot be null");
    if (codeHash == null || codeHash.isBlank()) {
      throw new IllegalArgumentException("codeHash must not be blank");
    }
  }

  public static RecoveryCode issue(Username username, String codeHash, Instant now) {
    return new RecoveryCode(UUID.randomUUID(), username, codeHash, now, null);
  }

  public boolean isUsed() {
    return usedAt != null;
  }

  public RecoveryCode use(Instant now) {
    if (isUsed()) {
      throw new IllegalStateException("recovery code already used");
    }
    return new RecoveryCode(codeId, username, codeHash, createdAt, now);
  }
}
