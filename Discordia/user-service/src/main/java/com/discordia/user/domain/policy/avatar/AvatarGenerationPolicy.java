package com.discordia.user.domain.policy.avatar;

import com.discordia.user.domain.exception.InvalidAvatarValidationException;

public final class AvatarGenerationPolicy {
  private AvatarGenerationPolicy() {}

  public static void run(long generation) {
    if (generation <= 0)
      throw new InvalidAvatarValidationException("Invalid avatar storage reference");
  }
}
