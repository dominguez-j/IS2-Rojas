package com.discordia.user.domain.policy.avatar;

public final class AvatarRemovalSequencePolicy {
  private AvatarRemovalSequencePolicy() {}

  public static void run(long sequence) {
    if (sequence < 0) throw new IllegalArgumentException("Invalid avatar removal sequence");
  }
}
