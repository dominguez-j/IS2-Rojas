package com.discordia.bis.application.command.outbox.confirmPublication;

import com.discordia.bis.application.exception.MissingOutboxEvent;
import com.discordia.bis.application.port.out.ConfigVault;
import com.discordia.bis.application.port.out.OutboxRepository;
import com.discordia.bis.application.port.out.PayloadService;
import com.discordia.bis.application.port.out.TaskRepository;
import com.discordia.bis.application.port.out.TransactionManager;
import com.discordia.bis.application.result.MutationResult;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Component;

@RequiredArgsConstructor
@Component
@ConditionalOnExpression(ConfigVault.OUTBOX_FLOWS)
public final class ConfirmPublicationHandlerImpl implements ConfirmPublicationHandler {
  private final TaskRepository taskRepository;
  private final OutboxRepository outboxRepository;
  private final TransactionManager transactionManager;
  private final PayloadService payloadService;

  @Override
  public MutationResult handle(ConfirmPublication command) {
    var claim = command.claim();
    return this.transactionManager.transact(
        () -> {
          if (!this.taskRepository.markTaskCompleted(claim.taskId(), claim.token()))
            return new MutationResult(false);
          var task =
              this.taskRepository.getById(claim.taskId()).orElseThrow(MissingOutboxEvent::new);
          var entry =
              this.outboxRepository
                  .findById(this.payloadService.getUuidFromPayload(task.payload(), "event_id"))
                  .orElseThrow(MissingOutboxEvent::new);
          if (!this.outboxRepository.markEntrySent(entry)) throw new MissingOutboxEvent();
          return new MutationResult(true);
        });
  }
}
