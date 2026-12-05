package com.discordia.user.domain.policy.avatar;

import com.discordia.user.domain.exception.InvalidAvatarValidationException;

public final class AvatarRejectionPolicy {
  private AvatarRejectionPolicy() {}

  public static void run(boolean approved, boolean targetPresent, String reason) {
    if (!approved
        && (targetPresent
            || reason == null
            || reason.isBlank()
            || reason.length() > 200
            || reason.indexOf('\0') >= 0))
      throw new InvalidAvatarValidationException(
          "Rejected avatar requires a reason and no validated object");
  }
}
