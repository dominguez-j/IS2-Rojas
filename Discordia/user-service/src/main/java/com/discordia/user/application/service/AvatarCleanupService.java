package com.discordia.user.application.service;

import com.discordia.user.application.port.out.AvatarCleanupPort;
import com.discordia.user.application.port.out.AvatarDeletionDispatchPort;
import com.discordia.user.domain.model.AvatarDeletion;
import com.discordia.user.domain.model.AvatarUpload;
import com.discordia.user.domain.port.out.AvatarDeletionRepositoryPort;
import java.time.Clock;
import java.time.Duration;
import lombok.RequiredArgsConstructor;

/**
 * Guarda una obligación de baja y su solicitud outbox dentro de la transacción del flujo de avatar.
 */
@RequiredArgsConstructor
public final class AvatarCleanupService implements AvatarCleanupPort {
  private final AvatarDeletionRepositoryPort avatarDeletionRepository;
  private final AvatarDeletionDispatchPort avatarDeletionOutboxPort;
  private final Clock applicationClock;
  private final Duration deletionExecutionCycleRetryInterval;
  private final long deletionSafetySeconds;

  @Override
  public void recordAvatarDeletionAndEnqueueRequest(AvatarUpload avatarUploadToCleanUp) {
    if (!avatarUploadToCleanUp.isDiscardedAndRequiresPhysicalDeletion())
      throw new IllegalArgumentException("Avatar upload has not been discarded");
    if (avatarDeletionRepository.findByUploadId(avatarUploadToCleanUp.uploadId()).isPresent())
      return;
    var avatarDeletionToRecord =
        AvatarDeletion.requested(
            avatarUploadToCleanUp,
            applicationClock.instant(),
            deletionExecutionCycleRetryInterval,
            deletionSafetySeconds);
    if (avatarDeletionRepository.findById(avatarDeletionToRecord.deletionId()).isPresent()) return;
    avatarDeletionRepository.save(avatarDeletionToRecord);
    avatarDeletionOutboxPort.enqueue(avatarDeletionToRecord);
  }
}
