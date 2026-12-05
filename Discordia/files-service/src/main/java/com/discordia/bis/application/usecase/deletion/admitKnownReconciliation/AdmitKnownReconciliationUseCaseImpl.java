package com.discordia.bis.application.usecase.deletion.admitKnownReconciliation;

import com.discordia.bis.application.command.deletion.recoverDeletions.RecoverDeletions;
import com.discordia.bis.application.command.deletion.recoverDeletions.RecoverDeletionsHandler;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@ConditionalOnExpression(
    "${bis.deletion.enabled:false} && ${bis.deletion.reconciliation-event-dispatch:false}")
public final class AdmitKnownReconciliationUseCaseImpl implements AdmitKnownReconciliationUseCase {
  private final RecoverDeletionsHandler handler;

  @Override
  public void handle(UUID uploadId) {
    handler.handle(new RecoverDeletions(1, Optional.of(uploadId), Optional.empty()));
  }
}
