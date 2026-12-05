package com.discordia.bis.application.usecase.validation.resolveValidationState;

import com.discordia.bis.application.command.validation.cancelValidationReceipt.CancelValidationReceiptHandler;
import com.discordia.bis.application.command.validation.lockValidationUpload.LockValidationUploadHandler;
import com.discordia.bis.application.exception.MessageConflict;
import com.discordia.bis.application.model.valueObject.TaskKind;
import com.discordia.bis.application.model.valueObject.ValidationProgress;
import com.discordia.bis.application.port.out.ConfigVault;
import com.discordia.bis.application.port.out.TaskRepository;
import com.discordia.bis.application.port.out.ValidationTaskCodec;
import com.discordia.bis.application.query.validation.findValidationProgress.FindValidationProgressHandler;
import com.discordia.bis.application.result.ValidationResult;
import com.discordia.bis.application.usecase.validation.validateImage.ValidateImage;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** Coordina control, identidad y cancelación dentro de la transacción del caso de uso exterior. */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "bis.validation.enabled", havingValue = "true")
public final class ResolveValidationStateUseCaseImpl implements ResolveValidationStateUseCase {
  private final LockValidationUploadHandler lock;
  private final FindValidationProgressHandler progress;
  private final CancelValidationReceiptHandler cancel;
  private final TaskRepository tasks;
  private final ConfigVault config;
  private final ValidationTaskCodec codec;

  @Override
  public ValidationResult handle(ValidateImage input) {
    var control = lock.handle(input).control();
    var existing = progress.handle(input);
    if (existing.isTerminal()) return existing;
    if (input.claim().isEmpty()) return new ValidationResult(ValidationProgress.RETRY);
    var claim = input.claim().orElseThrow();
    var task = tasks.getByIdAndTokenIfOwned(claim.taskId(), claim.token());
    if (task.isEmpty()) return new ValidationResult(ValidationProgress.RETRY);
    var current = task.orElseThrow();
    if (current.kind() != TaskKind.VALIDATE_IMAGE
        || !current.taskKey().equals(input.operationKey())
        || !codec.decode(current.payload()).identity().equals(input.identity()))
      throw new MessageConflict();
    // El lock del reclamo dura solo esta transacción; la renovación no revive reservas vencidas.
    if (!tasks.extendTokenDurationForTask(claim.taskId(), claim.token(), config.validationLease()))
      return new ValidationResult(ValidationProgress.RETRY);
    if (control.cancelled()) {
      cancel.handle(input);
      tasks.markTaskCompleted(claim.taskId(), claim.token());
      return new ValidationResult(ValidationProgress.TERMINAL);
    }
    var result = progress.handle(input);
    if (result.isTerminal()) tasks.markTaskCompleted(claim.taskId(), claim.token());
    return result;
  }
}
