package com.discordia.bis.application.usecase.thumbnail.publishThumbnailResult;

import com.discordia.bis.application.model.valueObject.*;
import com.discordia.bis.application.model.valueObject.ThumbnailJob;
import com.discordia.bis.application.port.out.*;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "bis.thumbnail.enabled", havingValue = "true")
public final class PublishThumbnailResultUseCaseImpl implements PublishThumbnailResultUseCase {
  private final OutboxRepository outbox;
  private final TaskRepository tasks;
  private final PayloadService payloads;
  private final ThumbnailEventEncoder encoder;

  @Override
  public void handle(ThumbnailJob job) {
    var at = job.completedAt().orElseThrow();
    var contract = ThumbnailContract.of(job.kind());
    outbox.save(
        new OutboxEntry(
            job.eventId(),
            job.taskKey(),
            contract.getEventType(),
            contract.getExchange(),
            contract.getRoutingKey(),
            encoder.encode(job),
            OutboxState.PENDING,
            at,
            null));
    tasks.enqueueTask(
        "outbox:" + job.eventId(),
        TaskKind.PUBLISH_OUTBOX,
        payloads.buildPayloadFromUuid("event_id", job.eventId()),
        at);
  }
}
