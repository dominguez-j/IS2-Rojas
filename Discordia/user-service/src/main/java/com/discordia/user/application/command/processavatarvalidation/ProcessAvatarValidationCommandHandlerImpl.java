package com.discordia.user.application.command.processavatarvalidation;

import com.discordia.user.application.port.out.AvatarCleanupPort;
import com.discordia.user.application.service.avatar.AvatarThumbnailInvalidator;
import com.discordia.user.application.service.avatar.AvatarThumbnailRefresh;
import com.discordia.user.domain.exception.InvalidAvatarValidationException;
import com.discordia.user.domain.model.AvatarUpload;
import com.discordia.user.domain.model.valueObject.AvatarUploadStatus;
import com.discordia.user.domain.modelService.avatar.AvatarSelectionService;
import com.discordia.user.domain.port.out.*;
import java.time.Clock;
import java.time.Instant;
import lombok.RequiredArgsConstructor;

/**
 * Procesa el resultado enviado por BIS y guarda selección, bajas e inbox en la transacción del
 * wrapper.
 */
@RequiredArgsConstructor
public final class ProcessAvatarValidationCommandHandlerImpl
    implements ProcessAvatarValidationCommandHandler {
  private final AvatarUploadRepositoryPort avatarUploadRepository;
  private final AvatarValidationInboxPort avatarValidationInbox;
  private final AvatarSettingsRepositoryPort avatarSettingsRepository;
  private final AvatarCleanupPort avatarDeletionRegistration;
  private final Clock applicationClock;
  private final AvatarSelectionService avatarSelectionService;
  private final AvatarThumbnailInvalidator thumbnails;
  private final AvatarThumbnailRefresh thumbnailRefresh;

  @Override
  public void handle(ProcessAvatarValidationCommand processValidationCommand) {
    var uploadOwnerUsername =
        avatarUploadRepository
            .findOwner(processValidationCommand.uploadId())
            .orElseThrow(() -> new InvalidAvatarValidationException("Unknown avatar upload"));
    avatarUploadRepository.lockOwner(uploadOwnerUsername);
    // Se recarga el intento después del bloqueo para decidir usando su último estado confirmado.
    AvatarUpload uploadAttemptReceivingValidation =
        avatarUploadRepository.findById(processValidationCommand.uploadId()).orElseThrow();
    var uploadAttemptAlreadyProcessedForEvent =
        avatarValidationInbox.findProcessedUpload(processValidationCommand.eventId());
    if (uploadAttemptAlreadyProcessedForEvent.isPresent()) {
      if (!uploadAttemptAlreadyProcessedForEvent.get().equals(processValidationCommand.uploadId()))
        throw new InvalidAvatarValidationException("Event ID reused for another upload");
      uploadAttemptReceivingValidation.applyImageValidationResult(
          processValidationCommand.validation(), false);
      return;
    }

    Instant processedAt = applicationClock.instant();
    var avatarSelectionAfterValidation =
        avatarSelectionService.applyValidationResultAndDetermineCurrentAvatar(
            uploadAttemptReceivingValidation,
            processValidationCommand.validation(),
            avatarUploadRepository.findCurrent(uploadOwnerUsername),
            avatarSettingsRepository.findByOwner(uploadOwnerUsername),
            processedAt);

    if (uploadAttemptReceivingValidation.validation() == null) {
      avatarSelectionAfterValidation
          .previousCurrentAvatarMarkedAsSuperseded()
          .ifPresent(
              previousAvatarMarkedAsSuperseded -> {
                avatarUploadRepository.save(previousAvatarMarkedAsSuperseded);
                avatarDeletionRegistration.recordAvatarDeletionAndEnqueueRequest(
                    previousAvatarMarkedAsSuperseded);
                thumbnails.invalidate(previousAvatarMarkedAsSuperseded.uploadId(), processedAt);
              });
      AvatarUpload uploadAttemptAfterValidation =
          avatarSelectionAfterValidation.uploadAttemptAfterValidation();
      avatarUploadRepository.save(uploadAttemptAfterValidation);
      if (uploadAttemptAfterValidation.status() != AvatarUploadStatus.VALID) {
        // Un resultado tardío no puede revivir una miniatura de un intento descartado.
        thumbnails.invalidate(uploadAttemptAfterValidation.uploadId(), processedAt);
      } else {
        thumbnailRefresh.whenApproved(uploadAttemptAfterValidation);
      }
      if (uploadAttemptAfterValidation.isDiscardedAndRequiresPhysicalDeletion()) {
        avatarDeletionRegistration.recordAvatarDeletionAndEnqueueRequest(
            uploadAttemptAfterValidation);
      }
    }
    avatarValidationInbox.recordProcessed(
        processValidationCommand.eventId(), processValidationCommand.uploadId(), processedAt);
  }
}
