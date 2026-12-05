package com.discordia.user.domain.model.valueObject;

import com.discordia.user.domain.policy.avatar.AvatarContentTypePolicy;

public record AvatarContentType(String value) {
  public AvatarContentType {
    AvatarContentTypePolicy.run(value);
  }
}
