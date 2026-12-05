package com.discordia.user.domain.policy.avatar;

import com.discordia.user.domain.exception.UserAccessDeniedException;
import com.discordia.user.domain.model.valueObject.Username;

public final class AvatarOwnerPolicy {
  private AvatarOwnerPolicy() {}

  public static void run(Username owner, Username requester) {
    if (!owner.equals(requester))
      throw new UserAccessDeniedException("Only the profile owner can change its avatar");
  }
}
