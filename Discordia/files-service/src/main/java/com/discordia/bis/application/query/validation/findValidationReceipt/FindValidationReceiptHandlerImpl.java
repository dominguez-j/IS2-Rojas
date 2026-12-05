package com.discordia.bis.application.query.validation.findValidationReceipt;

import com.discordia.bis.application.model.factory.validationInbox.ValidationInboxFactory;
import com.discordia.bis.application.port.out.InboxRepository;
import com.discordia.bis.application.port.out.TimeProvider;
import com.discordia.bis.application.result.ValidationReceiptResult;
import com.discordia.bis.application.usecase.validation.validateImage.ValidateImage;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** Obtiene un recibo existente o construye un candidato, sin escribir en la base. */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "bis.validation.enabled", havingValue = "true")
public final class FindValidationReceiptHandlerImpl implements FindValidationReceiptHandler {
  private final InboxRepository inbox;
  private final TimeProvider clock;
  private final ValidationInboxFactory factory;

  @Override
  public ValidationReceiptResult handle(ValidateImage input) {
    return new ValidationReceiptResult(
        inbox.getByKey(input.operationKey()).orElseGet(() -> factory.create(input, clock.now())));
  }
}
