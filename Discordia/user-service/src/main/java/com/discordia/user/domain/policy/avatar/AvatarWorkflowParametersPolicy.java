package com.discordia.user.domain.policy.avatar;

import java.time.Duration;

public final class AvatarWorkflowParametersPolicy {
  private AvatarWorkflowParametersPolicy() {}

  public static void run(Duration confirmationGrace) {
    if (confirmationGrace == null || confirmationGrace.isNegative() || confirmationGrace.isZero())
      throw new IllegalArgumentException("Invalid avatar policy");
  }
}
