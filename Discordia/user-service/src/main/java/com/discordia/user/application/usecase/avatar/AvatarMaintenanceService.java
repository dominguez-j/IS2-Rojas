package com.discordia.user.application.usecase.avatar;

import com.discordia.user.application.command.expireavatarupload.*;
import com.discordia.user.application.command.retryavatardeletion.*;
import com.discordia.user.application.port.in.AvatarMaintenanceUseCase;
import com.discordia.user.domain.port.out.AvatarDeletionRepositoryPort;
import com.discordia.user.domain.port.out.AvatarUploadRepositoryPort;
import java.time.Clock;
import lombok.RequiredArgsConstructor;

/** Consulta IDs de trabajo pendiente y ejecuta un comando transaccional por cada ID del lote. */
@RequiredArgsConstructor
public final class AvatarMaintenanceService implements AvatarMaintenanceUseCase {
  private final AvatarUploadRepositoryPort avatarUploadRepository;
  private final AvatarDeletionRepositoryPort avatarDeletionRepository;
  private final ExpireAvatarUploadCommandHandler expireAvatarUploadCommandHandler;
  private final RetryAvatarDeletionCommandHandler retryAvatarDeletionCommandHandler;
  private final Clock applicationClock;

  @Override
  public void expireUploadAttemptsPastConfirmationDeadline(int maximumUploadAttemptsPerBatch) {
    requirePositiveBatchSize(maximumUploadAttemptsPerBatch);
    avatarUploadRepository
        .findUnconfirmedDue(applicationClock.instant(), maximumUploadAttemptsPerBatch)
        .forEach(
            uploadAttemptId ->
                expireAvatarUploadCommandHandler.handle(
                    new ExpireAvatarUploadCommand(uploadAttemptId)));
  }

  @Override
  public void requestNextExecutionCycleForDueAvatarDeletions(int maximumDeletionRequestsPerBatch) {
    requirePositiveBatchSize(maximumDeletionRequestsPerBatch);
    avatarDeletionRepository
        .findDue(applicationClock.instant(), maximumDeletionRequestsPerBatch)
        .forEach(
            avatarDeletionId ->
                retryAvatarDeletionCommandHandler.handle(
                    new RetryAvatarDeletionCommand(avatarDeletionId)));
  }

  private static void requirePositiveBatchSize(int maximumItemsPerBatch) {
    if (maximumItemsPerBatch < 1)
      throw new IllegalArgumentException("Avatar batch limit must be positive");
  }
}
