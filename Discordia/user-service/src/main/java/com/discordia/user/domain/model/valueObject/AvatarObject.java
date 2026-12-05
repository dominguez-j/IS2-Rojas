package com.discordia.user.domain.model.valueObject;

import com.discordia.user.domain.policy.avatar.AvatarBucketNamePolicy;
import com.discordia.user.domain.policy.avatar.AvatarGenerationPolicy;
import com.discordia.user.domain.policy.avatar.AvatarObjectNamePolicy;

public record AvatarObject(String bucket, String name, long generation) {
  public AvatarObject {
    AvatarBucketNamePolicy.run(bucket);
    AvatarObjectNamePolicy.run(name);
    AvatarGenerationPolicy.run(generation);
  }
}
