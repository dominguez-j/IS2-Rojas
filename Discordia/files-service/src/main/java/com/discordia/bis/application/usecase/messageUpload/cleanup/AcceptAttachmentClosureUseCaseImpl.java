package com.discordia.bis.application.usecase.messageUpload.cleanup;

import com.discordia.bis.application.model.valueObject.AttachmentClosureResult;
import com.discordia.bis.application.port.out.AttachmentCleanupDispatch;
import com.discordia.bis.application.port.out.AttachmentCleanupExecutionRepository;
import com.discordia.bis.application.port.out.AttachmentCleanupExecutionRepository.Generation;
import com.discordia.bis.application.port.out.ConfigVault;
import com.discordia.bis.application.port.out.MessageUploadReservationRepository;
import com.discordia.bis.application.port.out.TransactionManager;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "bis.message-upload.cleanup.enabled", havingValue = "true")
public final class AcceptAttachmentClosureUseCaseImpl implements AcceptAttachmentClosureUseCase {
  private final TransactionManager transactions;
  private final AttachmentCleanupExecutionRepository work;
  private final MessageUploadReservationRepository reservations;
  private final AttachmentCleanupDispatch dispatch;
  private final ConfigVault config;

  @Override
  public void handle(UUID uploadId, AttachmentClosureResult result) {
    var publish =
        transactions.transact(
            () ->
                reservations
                    .lockByUploadId(uploadId)
                    .filter(reservation -> work.acceptClosure(uploadId, result))
                    .map(
                        reservation -> {
                          if (result == AttachmentClosureResult.CLOSED) {
                            reservations.close(uploadId);
                            return work.enqueueGeneration(
                                uploadId,
                                reservation
                                    .finalization()
                                    .map(
                                        value ->
                                            new Generation(
                                                value.object().bucket(),
                                                value.object().generation()))
                                    .orElseGet(
                                        () -> new Generation(config.messageUploadBucket(), 0)));
                          }
                          return result == AttachmentClosureResult.NOT_DUE;
                        }));
    if (result == AttachmentClosureResult.CONFLICT && publish.isPresent()) {
      log.atError()
          .addKeyValue("event.action", "attachment.cleanup.close")
          .addKeyValue("error.code", "ATTACHMENT_CLEANUP_CLOSURE_CONFLICT")
          .addKeyValue("upload_id", uploadId)
          .log("Messaging rejected the attachment identity");
    }
    if (publish.orElse(false)) dispatch.wake(uploadId);
  }
}
