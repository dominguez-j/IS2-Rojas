package com.discordia.user.domain.policy.avatar;

import com.discordia.user.domain.exception.InvalidAvatarColorException;

public final class AvatarColorPolicy {
  private AvatarColorPolicy() {}

  public static void run(String value) {
    if (value == null || !value.matches("#[0-9a-fA-F]{6}")) throw new InvalidAvatarColorException();
  }
}
