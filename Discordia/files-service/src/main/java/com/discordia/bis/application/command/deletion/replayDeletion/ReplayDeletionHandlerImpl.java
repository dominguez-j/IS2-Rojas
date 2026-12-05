package com.discordia.bis.application.command.deletion.replayDeletion;

import com.discordia.bis.application.model.valueObject.DeletionKeys;
import com.discordia.bis.application.model.valueObject.DeletionRequest;
import com.discordia.bis.application.model.valueObject.TaskKind;
import com.discordia.bis.application.port.out.*;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@RequiredArgsConstructor
@Component
@ConditionalOnProperty(name = "bis.deletion.enabled", havingValue = "true")
public class ReplayDeletionHandlerImpl implements ReplayDeletionHandler {
  private final TaskRepository taskRepository;
  private final InboxRepository inboxRepository;
  private final OutboxRepository outboxRepository;
  private final PayloadService payloadService;
  private final TimeProvider timeProvider;

  @Override
  public void handle(DeletionRequest deletionRequest) {
    var outboxEntry =
        this.outboxRepository.setPendingByKeyOrFailAndGet(
            DeletionKeys.result(deletionRequest.deletionId()));
    this.taskRepository.enqueueTask(
        "outbox:" + outboxEntry.eventId() + ":replay:" + deletionRequest.requestNo(),
        TaskKind.PUBLISH_OUTBOX,
        this.payloadService.buildPayloadFromUuid("event_id", outboxEntry.eventId()),
        this.timeProvider.now());
    this.inboxRepository.markCompletedByKeyOrFail(DeletionKeys.receipt(deletionRequest.eventId()));
  }
}
