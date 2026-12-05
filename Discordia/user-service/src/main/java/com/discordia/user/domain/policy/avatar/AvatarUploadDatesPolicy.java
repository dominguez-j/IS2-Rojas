package com.discordia.user.domain.policy.avatar;

import java.time.Instant;

public final class AvatarUploadDatesPolicy {
  private AvatarUploadDatesPolicy() {}

  public static void run(Instant requestedAt, Instant urlExpiresAt, Instant confirmationDeadline) {
    AvatarRequiredParametersPolicy.run(requestedAt, urlExpiresAt, confirmationDeadline);
    if (!confirmationDeadline.isAfter(urlExpiresAt) || !urlExpiresAt.isAfter(requestedAt))
      throw new IllegalArgumentException("Invalid avatar upload attempt");
  }
}
