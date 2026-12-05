package com.discordia.user.domain.model.valueObject;

import com.discordia.user.domain.policy.avatar.AvatarColorPolicy;
import java.util.Locale;

public record AvatarColor(String value) {
  public AvatarColor {
    AvatarColorPolicy.run(value);
    value = value.toUpperCase(Locale.ROOT);
  }
}
