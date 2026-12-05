package com.discordia.user.domain.policy.avatar;

import com.discordia.user.domain.exception.InvalidAvatarValidationException;

public final class AvatarBucketNamePolicy {
  private AvatarBucketNamePolicy() {}

  public static void run(String bucket) {
    if (bucket == null || bucket.isBlank() || bucket.length() > 222 || bucket.indexOf('\0') >= 0)
      throw new InvalidAvatarValidationException("Invalid avatar storage reference");
  }
}
