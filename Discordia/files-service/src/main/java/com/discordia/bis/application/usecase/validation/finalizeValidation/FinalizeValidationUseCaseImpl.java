package com.discordia.bis.application.usecase.validation.finalizeValidation;

import com.discordia.bis.application.command.validation.completeValidation.CompleteValidation;
import com.discordia.bis.application.port.out.WorkflowLog;
import com.discordia.bis.application.result.MutationResult;
import com.discordia.bis.application.usecase.validation.completeValidation.CompleteValidationUseCase;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@RequiredArgsConstructor
@Component
@ConditionalOnProperty(name = "bis.validation.enabled", havingValue = "true")
public final class FinalizeValidationUseCaseImpl implements FinalizeValidationUseCase {
  private final CompleteValidationUseCase complete;
  private final WorkflowLog log;

  @Override
  public MutationResult handle(CompleteValidation input) {
    var result = complete.handle(input);
    if (result.applied()) log.validationCompleted(input.validation(), input.result());
    return result;
  }
}
