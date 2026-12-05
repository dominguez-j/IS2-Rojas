package com.discordia.user.domain.policy.avatar;

import com.discordia.user.domain.exception.InvalidAvatarValidationException;
import java.time.Instant;

public final class AvatarValidationDatesPolicy {
  private AvatarValidationDatesPolicy() {}

  public static void run(boolean sourcePresent, Instant uploadedAt, Instant validatedAt) {
    if (!sourcePresent
        || uploadedAt == null
        || validatedAt == null
        || validatedAt.isBefore(uploadedAt))
      throw new InvalidAvatarValidationException("Invalid avatar validation timestamps or source");
  }
}
