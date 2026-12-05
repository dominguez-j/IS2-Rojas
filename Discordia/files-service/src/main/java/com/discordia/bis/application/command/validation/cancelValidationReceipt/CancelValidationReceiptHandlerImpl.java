package com.discordia.bis.application.command.validation.cancelValidationReceipt;

import com.discordia.bis.application.model.factory.validationInbox.ValidationInboxFactory;
import com.discordia.bis.application.port.out.InboxRepository;
import com.discordia.bis.application.port.out.TimeProvider;
import com.discordia.bis.application.result.CommandCompletedResult;
import com.discordia.bis.application.usecase.validation.validateImage.ValidateImage;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** Cancela un recibo nuevo o FAILED, conservando resultados completados; requiere transacción. */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "bis.validation.enabled", havingValue = "true")
public final class CancelValidationReceiptHandlerImpl implements CancelValidationReceiptHandler {
  private final InboxRepository inbox;
  private final TimeProvider clock;
  private final ValidationInboxFactory factory;

  @Override
  public CommandCompletedResult handle(ValidateImage input) {
    var receipt =
        inbox.getByKey(input.operationKey()).orElseGet(() -> factory.create(input, clock.now()));
    receipt.validationProgress(input.identity(), clock.now());
    var cancelled = receipt.cancelValidation();
    if (cancelled != receipt) inbox.save(cancelled);
    return new CommandCompletedResult();
  }
}
