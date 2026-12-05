package com.discordia.user.domain.policy.avatar;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

public final class AvatarDeletionParametersPolicy {
  private AvatarDeletionParametersPolicy() {}

  public static void run(
      UUID deletionId,
      UUID uploadId,
      String reason,
      Instant notBefore,
      long requestNumber,
      UUID eventId,
      Instant retryAfter) {
    Objects.requireNonNull(deletionId);
    Objects.requireNonNull(uploadId);
    Objects.requireNonNull(eventId);
    Objects.requireNonNull(notBefore);
    Objects.requireNonNull(retryAfter);
    if (reason == null
        || reason.isBlank()
        || reason.length()
            > com.discordia.user.domain.contract.AvatarContractVault.MAX_REASON_LENGTH
        || requestNumber < 1
        || retryAfter.isBefore(notBefore)) {
      throw new IllegalArgumentException("Invalid avatar deletion");
    }
  }
}
