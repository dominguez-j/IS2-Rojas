package com.discordia.bis.application.query.outbox.findPendingEvent;

import com.discordia.bis.application.model.factory.pendingEvent.PendingEventFactory;
import com.discordia.bis.application.model.valueObject.OutboxState;
import com.discordia.bis.application.model.valueObject.TaskKind;
import com.discordia.bis.application.port.out.ConfigVault;
import com.discordia.bis.application.port.out.OutboxRepository;
import com.discordia.bis.application.port.out.PayloadService;
import com.discordia.bis.application.port.out.TaskRepository;
import com.discordia.bis.application.result.PendingEventResult;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Component;

@RequiredArgsConstructor
@Component
@ConditionalOnExpression(ConfigVault.OUTBOX_FLOWS)
public final class FindPendingEventHandlerImpl implements FindPendingEventHandler {
  private final TaskRepository taskRepository;
  private final OutboxRepository outboxRepository;
  private final PendingEventFactory pendingEventFactory;
  private final PayloadService payloadService;

  @Override
  public PendingEventResult handle(FindPendingEvent query) {
    var claim = query.claim();
    var pendingEvent =
        this.taskRepository
            .getByIdAndTokenIfOwned(claim.taskId(), claim.token())
            .filter(task -> task.kind() == TaskKind.PUBLISH_OUTBOX)
            .flatMap(
                task ->
                    this.outboxRepository.findById(
                        this.payloadService.getUuidFromPayload(task.payload(), "event_id")))
            .filter(entry -> OutboxState.PENDING.equals(entry.state()))
            .map(this.pendingEventFactory::fromOutboxEntry);
    return new PendingEventResult(pendingEvent);
  }
}
