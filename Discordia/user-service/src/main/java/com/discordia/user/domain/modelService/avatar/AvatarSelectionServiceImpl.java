package com.discordia.user.domain.modelService.avatar;

import static com.discordia.user.domain.contract.AvatarContractVault.REMOVED;

import com.discordia.user.domain.model.AvatarSettings;
import com.discordia.user.domain.model.AvatarUpload;
import com.discordia.user.domain.model.valueObject.AvatarUploadStatus;
import com.discordia.user.domain.model.valueObject.AvatarValidation;
import java.time.Instant;
import java.util.Optional;

/** Aplica las reglas de selección del avatar usando únicamente los modelos recibidos. */
public final class AvatarSelectionServiceImpl implements AvatarSelectionService {
  @Override
  public AvatarSelectionAfterValidation applyValidationResultAndDetermineCurrentAvatar(
      AvatarUpload uploadAttemptReceivingValidation,
      AvatarValidation imageValidationResultReceivedFromBis,
      Optional<AvatarUpload> currentApprovedAvatarUpload,
      Optional<AvatarSettings> ownerAvatarPreferences,
      Instant validationResultReceivedAt) {
    var uploadAttemptAfterDeadlineCheck =
        uploadAttemptReceivingValidation.expireIfUnconfirmed(validationResultReceivedAt);
    boolean uploadAttemptWasExplicitlyCancelled =
        ownerAvatarPreferences
            .map(
                avatarPreferences ->
                    avatarPreferences.excludes(uploadAttemptReceivingValidation.requestSequence()))
            .orElse(false);
    boolean approvedUploadCanBecomeCurrentAvatar =
        uploadAttemptAfterDeadlineCheck.cancelledAt() == null
            && !uploadAttemptWasExplicitlyCancelled
            && (currentApprovedAvatarUpload.isEmpty()
                || currentApprovedAvatarUpload.get().requestSequence()
                    < uploadAttemptReceivingValidation.requestSequence());

    AvatarUpload uploadAttemptAfterValidation =
        uploadAttemptAfterDeadlineCheck.applyImageValidationResult(
            imageValidationResultReceivedFromBis, approvedUploadCanBecomeCurrentAvatar);

    if (uploadAttemptReceivingValidation.validation() != null) {
      return new AvatarSelectionAfterValidation(uploadAttemptAfterValidation, Optional.empty());
    }
    if (uploadAttemptWasExplicitlyCancelled
        && uploadAttemptAfterValidation.validation().approved()) {
      uploadAttemptAfterValidation =
          uploadAttemptAfterValidation.cancel(REMOVED, validationResultReceivedAt);
    }

    Optional<AvatarUpload> previousCurrentAvatarMarkedAsSuperseded =
        uploadAttemptAfterValidation.status() == AvatarUploadStatus.VALID
            ? currentApprovedAvatarUpload.map(AvatarUpload::supersede)
            : Optional.empty();
    return new AvatarSelectionAfterValidation(
        uploadAttemptAfterValidation, previousCurrentAvatarMarkedAsSuperseded);
  }
}
