package com.discordia.user.application.command.updateavatarcolor;

import com.discordia.user.application.service.AvatarProfileAccess;
import com.discordia.user.domain.exception.ProfileNotFoundException;
import com.discordia.user.domain.model.AvatarSettings;
import com.discordia.user.domain.model.valueObject.*;
import com.discordia.user.domain.policy.avatar.AvatarOwnerPolicy;
import com.discordia.user.domain.port.out.*;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
public final class UpdateAvatarColorCommandHandlerImpl implements UpdateAvatarColorCommandHandler {
  private final AvatarProfileAccess access;
  private final AvatarUploadRepositoryPort uploads;
  private final AvatarSettingsRepositoryPort settings;

  @Override
  public void handle(UpdateAvatarColorCommand command) {
    var owner = new Username(command.username());
    AvatarOwnerPolicy.run(owner, command.requesterUsername());
    var color = new AvatarColor(command.color());
    if (!uploads.lockOwner(owner)) throw new ProfileNotFoundException("Profile owner not found");
    access.requireOwner(owner, command.requesterUsername());
    var preferences =
        settings.findByOwner(owner).orElseGet(() -> new AvatarSettings(owner, null, 0));
    settings.save(preferences.changeColor(color));
  }
}
