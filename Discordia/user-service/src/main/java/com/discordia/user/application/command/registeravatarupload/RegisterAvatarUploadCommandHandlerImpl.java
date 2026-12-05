package com.discordia.user.application.command.registeravatarupload;

import com.discordia.user.application.exception.SignedUrlUnavailableException;
import com.discordia.user.domain.exception.ProfileNotFoundException;
import com.discordia.user.domain.model.AvatarUpload;
import com.discordia.user.domain.model.valueObject.AvatarUploadStatus;
import com.discordia.user.domain.policy.AvatarUploadPolicy;
import com.discordia.user.domain.port.out.AvatarUploadRepositoryPort;
import com.discordia.user.domain.port.out.UserProfileRepositoryPort;
import java.time.Clock;
import java.time.Instant;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
public final class RegisterAvatarUploadCommandHandlerImpl
    implements RegisterAvatarUploadCommandHandler {
  private final AvatarUploadRepositoryPort uploads;
  private final UserProfileRepositoryPort profiles;
  private final AvatarUploadPolicy policy;
  private final Clock clock;

  @Override
  public void handle(RegisterAvatarUploadCommand command) {
    if (!uploads.lockOwner(command.owner()))
      throw new ProfileNotFoundException("Profile owner not found");
    profiles
        .findProfileWithoutLogicalDeletionByOwnerUsername(command.owner())
        .orElseThrow(() -> new ProfileNotFoundException("Profile not found"));
    Instant now = clock.instant();
    var signed = command.signedUrl();
    if (!signed.expiresAt().isAfter(now))
      throw new SignedUrlUnavailableException(
          new IllegalStateException("Upload URL expired before registration"));
    uploads.save(
        new AvatarUpload(
            signed.uploadId(),
            command.owner(),
            uploads.nextRequestSequence(command.owner()),
            command.contentType(),
            signed.bucket(),
            signed.objectName(),
            now,
            signed.expiresAt(),
            signed.expiresAt().plus(policy.confirmationGrace()),
            AvatarUploadStatus.UNCONFIRMED,
            null,
            null,
            null,
            command.crop()));
  }
}
