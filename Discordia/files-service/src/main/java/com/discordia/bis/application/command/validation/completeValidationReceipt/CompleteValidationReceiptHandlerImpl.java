package com.discordia.bis.application.command.validation.completeValidationReceipt;

import com.discordia.bis.application.model.factory.validationInbox.ValidationInboxFactory;
import com.discordia.bis.application.port.out.InboxRepository;
import com.discordia.bis.application.port.out.TimeProvider;
import com.discordia.bis.application.result.CommandCompletedResult;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Completa el inbox con el JSON del resultado, sin confirmar al broker; requiere transacción
 * activa.
 */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "bis.validation.enabled", havingValue = "true")
public final class CompleteValidationReceiptHandlerImpl
    implements CompleteValidationReceiptHandler {
  private final InboxRepository inbox;
  private final ValidationInboxFactory factory;
  private final TimeProvider clock;

  @Override
  public CommandCompletedResult handle(CompleteValidationReceipt input) {
    var receipt =
        inbox
            .getByKey(input.validation().operationKey())
            .orElseGet(() -> factory.create(input.validation(), clock.now()));
    inbox.save(receipt.completeValidation(input.payload()));
    return new CommandCompletedResult();
  }
}
