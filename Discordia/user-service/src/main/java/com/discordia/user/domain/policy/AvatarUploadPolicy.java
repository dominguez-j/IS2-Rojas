package com.discordia.user.domain.policy;

import com.discordia.user.domain.policy.avatar.AvatarWorkflowParametersPolicy;
import java.time.Duration;

public record AvatarUploadPolicy(Duration confirmationGrace) {
  public AvatarUploadPolicy {
    AvatarWorkflowParametersPolicy.run(confirmationGrace);
  }
}
