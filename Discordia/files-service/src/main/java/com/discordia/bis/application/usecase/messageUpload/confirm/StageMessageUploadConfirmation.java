package com.discordia.bis.application.usecase.messageUpload.confirm;

import com.discordia.bis.application.model.factory.outboxEntry.OutboxEntryFactory;
import com.discordia.bis.application.model.valueObject.TaskKind;
import com.discordia.bis.application.port.out.ContractVault;
import com.discordia.bis.application.port.out.MessageUploadConfirmationEncoder;
import com.discordia.bis.application.port.out.OutboxRepository;
import com.discordia.bis.application.port.out.PayloadService;
import com.discordia.bis.application.port.out.TaskRepository;
import com.discordia.bis.application.port.out.TimeProvider;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** Records the outbox event and its task inside the transaction that confirms the generation. */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "bis.message-upload.confirmation.enabled", havingValue = "true")
public final class StageMessageUploadConfirmation {
  private final MessageUploadConfirmationEncoder encoder;
  private final OutboxEntryFactory entries;
  private final OutboxRepository outbox;
  private final TaskRepository tasks;
  private final PayloadService payloads;
  private final TimeProvider clock;

  void handle(UUID uploadId, long generation) {
    var now = clock.now();
    var payload = encoder.encode(uploadId, generation, now);
    outbox.save(entries.createAttachmentConfirmation(uploadId, payload, now));
    enqueue("outbox:" + uploadId, uploadId, now);
  }

  /** Records one new task if the original outbound event was already confirmed. */
  public void reopen(UUID uploadId) {
    if (outbox.reopenSent(uploadId, ContractVault.ATTACHMENT_CONFIRMATION_EVENT)) {
      enqueue("outbox:" + uploadId + ":replay:" + UUID.randomUUID(), uploadId, clock.now());
    }
  }

  private void enqueue(String key, UUID eventId, Instant now) {
    tasks.enqueueTask(
        key, TaskKind.PUBLISH_OUTBOX, payloads.buildPayloadFromUuid("event_id", eventId), now);
  }
}
