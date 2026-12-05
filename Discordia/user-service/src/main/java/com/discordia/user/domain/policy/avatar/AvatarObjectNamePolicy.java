package com.discordia.user.domain.policy.avatar;

import com.discordia.user.domain.exception.InvalidAvatarValidationException;

public final class AvatarObjectNamePolicy {
  private AvatarObjectNamePolicy() {}

  public static void run(String name) {
    if (name == null || name.isBlank() || name.length() > 1024 || name.indexOf('\0') >= 0)
      throw new InvalidAvatarValidationException("Invalid avatar storage reference");
  }
}
