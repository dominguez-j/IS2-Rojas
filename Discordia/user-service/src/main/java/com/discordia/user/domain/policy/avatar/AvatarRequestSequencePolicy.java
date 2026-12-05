package com.discordia.user.domain.policy.avatar;

public final class AvatarRequestSequencePolicy {
  private AvatarRequestSequencePolicy() {}

  public static void run(long sequence) {
    if (sequence <= 0) throw new IllegalArgumentException("Invalid avatar upload attempt");
  }
}
