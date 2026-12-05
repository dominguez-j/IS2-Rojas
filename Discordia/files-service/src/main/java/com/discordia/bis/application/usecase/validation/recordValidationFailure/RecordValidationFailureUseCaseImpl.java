package com.discordia.bis.application.usecase.validation.recordValidationFailure;

import com.discordia.bis.application.command.validation.recordValidationFailure.RecordValidationFailure;
import com.discordia.bis.application.model.valueObject.ValidationProgress;
import com.discordia.bis.application.port.out.ConfigVault;
import com.discordia.bis.application.port.out.InboxRepository;
import com.discordia.bis.application.port.out.TaskRepository;
import com.discordia.bis.application.port.out.TimeProvider;
import com.discordia.bis.application.port.out.TransactionManager;
import com.discordia.bis.application.query.validation.findValidationReceipt.FindValidationReceiptHandler;
import com.discordia.bis.application.result.ValidationFailureResult;
import com.discordia.bis.application.usecase.validation.resolveValidationState.ResolveValidationStateUseCase;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Consolida un fallo técnico con backoff y límite de cinco sin convertirlo en rechazo de contenido.
 */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "bis.validation.enabled", havingValue = "true")
public final class RecordValidationFailureUseCaseImpl implements RecordValidationFailureUseCase {
  private final TransactionManager transactions;
  private final ResolveValidationStateUseCase state;
  private final FindValidationReceiptHandler receipt;
  private final InboxRepository inbox;
  private final TimeProvider clock;
  private final TaskRepository tasks;

  @Override
  public ValidationFailureResult handle(RecordValidationFailure input) {
    return transactions.transact(
        () -> {
          var progress = state.handle(input.validation());
          if (progress.progress() != ValidationProgress.PROCESS)
            return new ValidationFailureResult(progress.progress(), false, false);
          var claim = input.validation().claim().orElseThrow();
          if (!tasks.recordFailure(claim.taskId(), claim.token()))
            return new ValidationFailureResult(ValidationProgress.RETRY, false, false);
          var task = tasks.getById(claim.taskId()).orElseThrow();
          var failed =
              receipt.handle(input.validation()).receipt().failValidation(clock.now()).toBuilder()
                  .nextAttemptAt(task.nextAttemptAt())
                  .build();
          inbox.save(failed);
          boolean exhausted = failed.technicalFailures() >= ConfigVault.TECHNICAL_ATTEMPT_LIMIT;
          return new ValidationFailureResult(
              exhausted ? ValidationProgress.TERMINAL : ValidationProgress.RETRY, true, exhausted);
        });
  }
}
