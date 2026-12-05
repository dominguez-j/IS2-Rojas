package com.discordia.user.application.command.expireavatarupload;

import com.discordia.user.application.service.avatar.AvatarThumbnailInvalidator;
import com.discordia.user.domain.port.out.AvatarUploadRepositoryPort;
import java.time.Clock;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
public final class ExpireAvatarUploadCommandHandlerImpl
    implements ExpireAvatarUploadCommandHandler {
  private final AvatarUploadRepositoryPort uploads;
  private final Clock clock;
  private final com.discordia.user.application.port.out.AvatarCleanupPort cleanup;
  private final AvatarThumbnailInvalidator thumbnails;

  @Override
  public void handle(ExpireAvatarUploadCommand command) {
    var initial = uploads.findOwner(command.uploadId());
    if (initial.isEmpty()) return;
    uploads.lockOwner(initial.get());
    var upload = uploads.findById(command.uploadId()).orElseThrow();
    var expired = upload.expireIfUnconfirmed(clock.instant());
    if (expired != upload) uploads.save(expired);
    if (expired.cancelledAt() != null) cleanup.recordAvatarDeletionAndEnqueueRequest(expired);
    thumbnails.invalidate(command.uploadId(), clock.instant());
  }
}
