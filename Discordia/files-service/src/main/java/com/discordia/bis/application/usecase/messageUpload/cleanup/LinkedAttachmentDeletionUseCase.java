package com.discordia.bis.application.usecase.messageUpload.cleanup;

import com.discordia.bis.application.model.MessageUploadReservation;
import com.discordia.bis.application.model.valueObject.LinkedAttachmentDeletion;
import com.discordia.bis.application.port.out.AttachmentCleanupDispatch;
import com.discordia.bis.application.port.out.AttachmentCleanupExecutionRepository;
import com.discordia.bis.application.port.out.AttachmentCleanupExecutionRepository.Generation;
import com.discordia.bis.application.port.out.AttachmentCleanupSignalPublisher;
import com.discordia.bis.application.port.out.ConfigVault;
import com.discordia.bis.application.port.out.LinkedAttachmentDeletionRepository;
import com.discordia.bis.application.port.out.LinkedAttachmentDeletionRepository.Record;
import com.discordia.bis.application.port.out.MessageUploadReservationRepository;
import com.discordia.bis.application.port.out.TransactionManager;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "bis.message-upload.linked-deletion.enabled", havingValue = "true")
public final class LinkedAttachmentDeletionUseCase {
  private final TransactionManager transactions;
  private final LinkedAttachmentDeletionRepository deletions;
  private final AttachmentCleanupExecutionRepository cleanup;
  private final MessageUploadReservationRepository reservations;
  private final AttachmentCleanupDispatch dispatch;
  private final AttachmentCleanupSignalPublisher publisher;
  private final ConfigVault config;

  public void admit(LinkedAttachmentDeletion command) {
    var decision = transactions.transact(() -> admitDurably(command));
    if (decision.result().isPresent()) publish(decision);
    else dispatch.wake(command.uploadId());
  }

  List<Record> complete(UUID uploadId) {
    return deletions.complete(uploadId);
  }

  void publish(Record decision) {
    try {
      publisher.publishLinkedDeletionResult(decision);
    } catch (RuntimeException failure) {
      log.atWarn()
          .addKeyValue("error.code", "LINKED_ATTACHMENT_DELETION_RESULT_PENDING")
          .addKeyValue("deletion_id", decision.command().deletionId())
          .addKeyValue("error.type", failure.getClass().getSimpleName())
          .log("Attachment deletion result remains available for replay");
    }
  }

  private Record admitDurably(LinkedAttachmentDeletion command) {
    var reservation = reservations.lockByUploadId(command.uploadId());
    boolean authorized = reservation.filter(value -> matches(value, command)).isPresent();
    boolean inserted = deletions.admit(command, authorized);
    if (inserted && authorized) {
      if (deletions.openCleanup(command.uploadId())) {
        var upload = reservation.orElseThrow();
        reservations.close(command.uploadId());
        cleanup.enqueueGeneration(
            command.uploadId(),
            upload
                .finalization()
                .map(value -> new Generation(value.object().bucket(), value.object().generation()))
                .orElseGet(() -> new Generation(config.messageUploadBucket(), 0)));
      }
      deletions.complete(command.uploadId());
    }
    return deletions
        .find(command.deletionId())
        .filter(record -> record.command().equals(command))
        .orElseThrow(
            () -> new IllegalArgumentException("Conflicting attachment deletion identity"));
  }

  private static boolean matches(
      MessageUploadReservation upload, LinkedAttachmentDeletion command) {
    return upload.actorId().equals(command.actorId())
        && upload.destination().scopeId().equals(command.scopeId())
        && upload.destination().serverId().isPresent() == "channel".equals(command.scopeType());
  }
}
