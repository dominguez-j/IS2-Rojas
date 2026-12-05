package com.discordia.bis.application.usecase.validation.prepareValidation;

import com.discordia.bis.application.command.validation.prepareValidation.PrepareValidation;
import com.discordia.bis.application.port.out.TransactionManager;
import com.discordia.bis.application.result.ValidationResult;
import com.discordia.bis.application.usecase.validation.resolveValidationState.ResolveValidationStateUseCase;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Autoriza el inicio de inspección en una transacción corta; exige y renueva el reclamo vigente.
 */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "bis.validation.enabled", havingValue = "true")
public final class PrepareValidationUseCaseImpl implements PrepareValidationUseCase {
  private final TransactionManager transactions;
  private final ResolveValidationStateUseCase state;

  @Override
  public ValidationResult handle(PrepareValidation input) {
    return transactions.transact(() -> state.handle(input.validation()));
  }
}
