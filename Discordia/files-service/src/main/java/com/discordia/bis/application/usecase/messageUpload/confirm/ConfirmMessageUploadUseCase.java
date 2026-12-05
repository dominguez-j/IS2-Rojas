package com.discordia.bis.application.usecase.messageUpload.confirm;

import com.discordia.bis.application.model.valueObject.MessageUploadFinalization;
import com.discordia.bis.application.port.out.AttachmentCleanupDispatch;
import com.discordia.bis.application.port.out.AttachmentCleanupExecutionRepository;
import com.discordia.bis.application.port.out.AttachmentCleanupExecutionRepository.Generation;
import com.discordia.bis.application.port.out.ConfigVault;
import com.discordia.bis.application.port.out.MessageUploadReservationRepository;
import com.discordia.bis.application.port.out.TransactionManager;
import com.discordia.bis.application.result.MessageUploadConfirmationResult;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "bis.message-upload.confirmation.enabled", havingValue = "true")
public final class ConfirmMessageUploadUseCase {
  private final ConfigVault config;
  private final TransactionManager transactions;
  private final MessageUploadReservationRepository reservations;
  private final Optional<AttachmentCleanupExecutionRepository> cleanup;
  private final Optional<AttachmentCleanupDispatch> dispatch;
  private final StageMessageUploadConfirmation publication;

  public MessageUploadConfirmationResult handle(MessageUploadFinalization event) {
    if (!config.messageUploadBucket().equals(event.object().bucket())) {
      return MessageUploadConfirmationResult.UNRESERVED;
    }
    var confirmation =
        transactions.transact(
            () -> {
              var reservation = reservations.lockByObjectKey(event.object().object());
              if (reservation.isEmpty())
                return new Confirmation(
                    MessageUploadConfirmationResult.UNRESERVED, Optional.empty());
              var attempt = reservation.orElseThrow();
              var result = attempt.evaluateFinalization(event);
              if (result == MessageUploadConfirmationResult.CONFIRMED) {
                reservations.saveFinalization(attempt.uploadId(), event);
                publication.handle(attempt.uploadId(), event.object().generation());
              }
              boolean scheduled =
                  result == MessageUploadConfirmationResult.CLOSED
                      && cleanup
                          .map(
                              work ->
                                  work.enqueueGeneration(
                                      attempt.uploadId(),
                                      new Generation(
                                          event.object().bucket(), event.object().generation())))
                          .orElse(false);
              return new Confirmation(
                  result, scheduled ? Optional.of(attempt.uploadId()) : Optional.empty());
            });
    confirmation
        .wake()
        .ifPresent(uploadId -> dispatch.ifPresent(publisher -> publisher.wake(uploadId)));
    return confirmation.result();
  }

  private record Confirmation(MessageUploadConfirmationResult result, Optional<UUID> wake) {}
}
