package com.discordia.user.domain.policy.avatar;

import static com.discordia.user.domain.contract.AvatarContractVault.*;

import com.discordia.user.domain.exception.InvalidAvatarContentTypeException;
import java.util.Set;

public final class AvatarContentTypePolicy {
  private static final Set<String> ALLOWED = Set.of(PNG, JPEG, WEBP);

  private AvatarContentTypePolicy() {}

  public static void run(String value) {
    if (value == null || !ALLOWED.contains(value)) throw new InvalidAvatarContentTypeException();
  }
}
