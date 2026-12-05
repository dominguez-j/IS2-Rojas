package com.discordia.bis.application.usecase.deletion.recoverDeletions;

import com.discordia.bis.application.command.deletion.recoverDeletions.RecoverDeletions;
import com.discordia.bis.application.command.deletion.recoverDeletions.RecoverDeletionsHandler;
import com.discordia.bis.application.port.out.TransactionManager;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "bis.deletion.enabled", havingValue = "true")
@RequiredArgsConstructor
public final class RecoverDeletionsUseCaseImpl implements RecoverDeletionsUseCase {
  private final RecoverDeletionsHandler handler;
  private final TransactionManager transactions;

  public int handle(int input) {
    var command = new RecoverDeletions(input, Optional.empty(), Optional.empty());
    return transactions.transact(() -> handler.handle(command));
  }
}
