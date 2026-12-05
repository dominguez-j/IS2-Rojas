package com.discordia.user.domain.policy.avatar;

import static com.discordia.user.domain.contract.AvatarContractVault.*;

import java.util.Objects;
import java.util.UUID;

public final class AvatarPendingLocationPolicy {
  private AvatarPendingLocationPolicy() {}

  public static void run(String bucket, String objectName, UUID uploadId) {
    if (bucket == null
        || bucket.isBlank()
        || !Objects.equals(objectName, PENDING_PREFIX + uploadId))
      throw new IllegalArgumentException("Invalid avatar upload attempt");
  }
}
