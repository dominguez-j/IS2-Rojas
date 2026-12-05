package com.discordia.bis.application.usecase.deletion.publishDeletionResult;

import com.discordia.bis.application.model.factory.outboxEntry.OutboxEntryFactory;
import com.discordia.bis.application.model.valueObject.DeletionContract;
import com.discordia.bis.application.model.valueObject.DeletionResult;
import com.discordia.bis.application.model.valueObject.TaskKind;
import com.discordia.bis.application.port.out.ContractVault;
import com.discordia.bis.application.port.out.OutboxRepository;
import com.discordia.bis.application.port.out.PayloadService;
import com.discordia.bis.application.port.out.TaskRepository;
import com.discordia.bis.application.query.deletion.getDeletionPublishKey.GetDeletionPublishKeyHandler;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@RequiredArgsConstructor
@Component
@ConditionalOnProperty(name = "bis.deletion.enabled", havingValue = "true")
public class PublishDeletionResultUseCaseImpl implements PublishDeletionResultUseCase {
  private final TaskRepository taskRepository;
  private final OutboxRepository outboxRepository;
  private final OutboxEntryFactory outboxEntryFactory;
  private final PayloadService payloadService;

  private final GetDeletionPublishKeyHandler getDeletionPublishKeyHandler;

  @Override
  public void handle(DeletionResult result) {
    var eventId = UUID.randomUUID();
    var now = result.completedAt();
    var contract = DeletionContract.of(result.kind());
    var payload =
        this.payloadService.buildPayloadFromMap(
            Map.of(
                "event_id",
                eventId.toString(),
                "event_type",
                contract.getCompletedEventType(),
                "deletion_id",
                result.deletionId().toString(),
                "upload_id",
                result.uploadId().toString(),
                "request_no",
                result.latestRequestNo(),
                "outcome",
                ContractVault.DELETION_COMPLETED_OUTCOME,
                "completed_at",
                now.toString()));
    this.outboxRepository.save(
        this.outboxEntryFactory.createDeletionResult(
            eventId,
            this.getDeletionPublishKeyHandler.handle(result.deletionId()),
            payload,
            now,
            contract));
    taskRepository.enqueueTask(
        "outbox:" + eventId,
        TaskKind.PUBLISH_OUTBOX,
        this.payloadService.buildPayloadFromUuid("event_id", eventId),
        now);
  }
}
