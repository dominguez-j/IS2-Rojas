package com.discordia.bis.application.query.validation.findValidationProgress;

import com.discordia.bis.application.model.valueObject.ValidationProgress;
import com.discordia.bis.application.port.out.InboxRepository;
import com.discordia.bis.application.port.out.TimeProvider;
import com.discordia.bis.application.result.ValidationResult;
import com.discordia.bis.application.usecase.validation.validateImage.ValidateImage;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** Consulta identidad, estado terminal y backoff; no inserta un inbox para una entrega nueva. */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "bis.validation.enabled", havingValue = "true")
public final class FindValidationProgressHandlerImpl implements FindValidationProgressHandler {
  private final InboxRepository inbox;
  private final TimeProvider clock;

  @Override
  public ValidationResult handle(ValidateImage input) {
    return new ValidationResult(
        inbox
            .getByKey(input.operationKey())
            .map(receipt -> receipt.validationProgress(input.identity(), clock.now()))
            .orElse(ValidationProgress.PROCESS));
  }
}
