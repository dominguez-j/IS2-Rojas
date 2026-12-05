package com.discordia.bis.application.usecase.validation.executeValidation;

import com.discordia.bis.application.model.valueObject.*;
import com.discordia.bis.application.port.out.*;
import com.discordia.bis.application.result.ValidationResult;
import com.discordia.bis.application.usecase.validation.validateImage.ValidateImageUseCase;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** Ejecuta la entrada durable solo si conserva el reclamo. */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "bis.validation.enabled", havingValue = "true")
public final class ExecuteValidationUseCaseImpl implements ExecuteValidationUseCase {
  private final TaskRepository tasks;
  private final ValidationTaskCodec codec;
  private final ValidateImageUseCase validation;

  @Override
  public ValidationResult handle(TaskClaim input) {

    if (input.kind() != TaskKind.VALIDATE_IMAGE)
      return new ValidationResult(ValidationProgress.RETRY);
    var task = tasks.getByIdAndTokenIfOwned(input.taskId(), input.token());
    if (task.isEmpty() || task.orElseThrow().kind() != TaskKind.VALIDATE_IMAGE)
      return new ValidationResult(ValidationProgress.RETRY);
    return validation.handle(codec.decode(task.orElseThrow().payload()).claimedBy(input));
  }
}
