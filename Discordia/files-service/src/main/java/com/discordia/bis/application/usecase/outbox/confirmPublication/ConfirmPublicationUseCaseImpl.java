package com.discordia.bis.application.usecase.outbox.confirmPublication;

import com.discordia.bis.application.command.outbox.confirmPublication.ConfirmPublication;
import com.discordia.bis.application.command.outbox.confirmPublication.ConfirmPublicationHandler;
import com.discordia.bis.application.model.valueObject.PendingEvent;
import com.discordia.bis.application.port.out.ConfigVault;
import com.discordia.bis.application.port.out.TransactionManager;
import com.discordia.bis.application.port.out.WorkflowLog;
import com.discordia.bis.application.result.MutationResult;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Component;

@RequiredArgsConstructor
@Component
@ConditionalOnExpression(ConfigVault.OUTBOX_FLOWS)
public final class ConfirmPublicationUseCaseImpl implements ConfirmPublicationUseCase {
  private final ConfirmPublicationHandler confirm;
  private final WorkflowLog log;
  private final TransactionManager transactionManager;

  @Override
  public MutationResult handle(ConfirmPublication input, Optional<PendingEvent> event) {
    var result = transactionManager.transact(() -> confirm.handle(input));
    if (result.applied()) event.ifPresent(value -> log.publicationConfirmed(value, input.claim()));
    return result;
  }
}
