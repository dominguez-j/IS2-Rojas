package com.discordia.user.application.service;

import com.discordia.user.application.port.out.*;
import com.discordia.user.domain.exception.*;
import com.discordia.user.domain.model.valueObject.Username;
import com.discordia.user.domain.policy.avatar.AvatarOwnerPolicy;
import com.discordia.user.domain.port.out.UserProfileRepositoryPort;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public final class AvatarProfileAccessImpl implements AvatarProfileAccess {
  private final UserRepositoryPort users;
  private final UserProfileRepositoryPort profiles;

  @Override
  public void requireReadable(Username owner, Username requester) {
    if (requester == null) throw new UserAccessDeniedException("User is not authenticated");
    users
        .findByUsername(owner)
        .filter(user -> user.deletedAt() == null)
        .orElseThrow(() -> new ProfileNotFoundException("Profile owner not found"));
    profiles
        .findProfileWithoutLogicalDeletionByOwnerUsername(owner)
        .orElseThrow(() -> new ProfileNotFoundException("Profile not found"));
  }

  @Override
  public void requireOwner(Username owner, Username requester) {
    AvatarOwnerPolicy.run(owner, requester);
    requireReadable(owner, requester);
  }
}
