package com.discordia.user.application.command.deleteavatar;

import static com.discordia.user.domain.contract.AvatarContractVault.*;

import com.discordia.user.application.port.out.*;
import com.discordia.user.application.service.AvatarProfileAccess;
import com.discordia.user.application.service.avatar.AvatarThumbnailInvalidator;
import com.discordia.user.domain.exception.ProfileNotFoundException;
import com.discordia.user.domain.model.AvatarSettings;
import com.discordia.user.domain.model.valueObject.Username;
import com.discordia.user.domain.policy.avatar.AvatarOwnerPolicy;
import com.discordia.user.domain.port.out.*;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
public final class DeleteAvatarCommandHandlerImpl implements DeleteAvatarCommandHandler {
  private final AvatarProfileAccess access;
  private final AvatarUploadRepositoryPort uploads;
  private final AvatarSettingsRepositoryPort settings;
  private final AvatarCleanupPort cleanup;
  private final AvatarThumbnailInvalidator thumbnails;
  private final java.time.Clock clock;

  @Override
  public void handle(DeleteAvatarCommand command) {
    var owner = new Username(command.username());
    AvatarOwnerPolicy.run(owner, command.requesterUsername());
    if (!uploads.lockOwner(owner)) throw new ProfileNotFoundException("Profile owner not found");
    access.requireOwner(owner, command.requesterUsername());
    thumbnails.invalidateAllForOwner(owner, clock.instant());
    var preferences =
        settings.findByOwner(owner).orElseGet(() -> new AvatarSettings(owner, null, 0));
    settings.save(preferences.removeThrough(uploads.nextRequestSequence(owner) - 1));
    uploads
        .findCurrent(owner)
        .ifPresent(
            current -> {
              var removed = current.cancel(REMOVED, clock.instant());
              uploads.save(removed);
              cleanup.recordAvatarDeletionAndEnqueueRequest(removed);
            });
    for (var pending : uploads.findUnconfirmed(owner)) {
      var removed = pending.cancel(REMOVED, clock.instant());
      uploads.save(removed);
      cleanup.recordAvatarDeletionAndEnqueueRequest(removed);
    }
  }
}
