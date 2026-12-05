package com.discordia.user.domain.policy.avatar;

import com.discordia.user.domain.model.valueObject.AvatarUploadStatus;

public final class AvatarInitialStatusPolicy {
  private AvatarInitialStatusPolicy() {}

  public static void run(AvatarUploadStatus status, Boolean approved) {
    AvatarRequiredParametersPolicy.run(status);
    if (status == AvatarUploadStatus.VALID && !Boolean.TRUE.equals(approved))
      throw new IllegalArgumentException("A valid avatar requires an approved validation");
  }
}
