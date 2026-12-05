package com.discordia.user.domain.policy.avatar;

import com.discordia.user.domain.exception.InvalidAvatarValidationException;

public final class AvatarApprovedImagePolicy {
  private AvatarApprovedImagePolicy() {}

  public static void run(
      boolean approved, boolean targetPresent, boolean contentTypePresent, Long sizeBytes) {
    if (approved
        && (!targetPresent
            || !contentTypePresent
            || sizeBytes == null
            || sizeBytes < 1
            || sizeBytes > com.discordia.user.domain.contract.AvatarContractVault.MAX_UPLOAD_BYTES))
      throw new InvalidAvatarValidationException(
          "Approved avatar requires a valid image reference and size");
  }
}
