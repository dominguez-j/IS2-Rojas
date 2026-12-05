package com.discordia.user.domain.policy.avatar;

import java.util.Objects;

public final class AvatarRequiredParametersPolicy {
  private AvatarRequiredParametersPolicy() {}

  public static void run(Object... parameters) {
    Objects.requireNonNull(parameters);
    for (Object parameter : parameters) Objects.requireNonNull(parameter);
  }
}
