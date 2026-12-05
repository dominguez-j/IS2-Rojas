package com.discordia.bis.application.command.outbox.recordPublicationFailure;

import com.discordia.bis.application.exception.MissingOutboxEvent;
import com.discordia.bis.application.port.out.ConfigVault;
import com.discordia.bis.application.port.out.TaskRepository;
import com.discordia.bis.application.port.out.TransactionManager;
import com.discordia.bis.application.result.PublicationFailureResult;
import java.time.Duration;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Component;

@RequiredArgsConstructor
@Component
@ConditionalOnExpression(ConfigVault.OUTBOX_FLOWS)
public final class RecordPublicationFailureHandlerImpl implements RecordPublicationFailureHandler {
  private final TaskRepository taskRepository;
  private final TransactionManager transactionManager;

  @Override
  public PublicationFailureResult handle(RecordPublicationFailure command) {
    var claim = command.claim();
    return this.transactionManager.transact(
        () -> {
          if (!this.taskRepository.recordFailure(claim.taskId(), claim.token()))
            return new PublicationFailureResult(false, false, Optional.empty());
          var task =
              this.taskRepository.getById(claim.taskId()).orElseThrow(MissingOutboxEvent::new);
          boolean exhausted = task.technicalFailures() == ConfigVault.TECHNICAL_ATTEMPT_LIMIT;
          return new PublicationFailureResult(
              true,
              exhausted,
              exhausted
                  ? Optional.empty()
                  : Optional.of(Duration.between(task.lastFailureAt(), task.nextAttemptAt())));
        });
  }
}
