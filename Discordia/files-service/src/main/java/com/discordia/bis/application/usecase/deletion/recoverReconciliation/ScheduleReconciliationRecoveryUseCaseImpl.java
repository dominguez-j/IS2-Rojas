package com.discordia.bis.application.usecase.deletion.recoverReconciliation;

import com.discordia.bis.application.command.deletion.recoverDeletions.RecoverDeletions;
import com.discordia.bis.application.command.deletion.recoverDeletions.RecoverDeletionsHandler;
import com.discordia.bis.application.port.out.DeletionObligationRepository;
import com.discordia.bis.application.port.out.PeriodicScheduler;
import com.discordia.bis.application.port.out.TaskExecutor;
import com.discordia.bis.application.port.out.TransactionManager;
import com.discordia.bis.application.result.PollingRegistrationResult;
import com.discordia.bis.application.usecase.deletion.dispatchReconciliation.ReconciliationTaskDispatch;
import java.time.Instant;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnExpression(
    "${bis.deletion.enabled:false} && ${bis.deletion.reconciliation-event-dispatch:false}")
public final class ScheduleReconciliationRecoveryUseCaseImpl
    implements ScheduleReconciliationRecoveryUseCase {
  private static final int BATCH_SIZE = 100;
  private final ReconciliationTaskDispatch dispatch;
  private final PeriodicScheduler scheduler;
  private final TaskExecutor executor;
  private final DeletionObligationRepository obligations;
  private final RecoverDeletionsHandler admission;
  private final TransactionManager transactions;

  public ScheduleReconciliationRecoveryUseCaseImpl(
      ReconciliationTaskDispatch dispatch,
      PeriodicScheduler scheduler,
      @Qualifier("deletionTaskExecutor") TaskExecutor executor,
      DeletionObligationRepository obligations,
      RecoverDeletionsHandler admission,
      TransactionManager transactions) {
    this.dispatch = dispatch;
    this.scheduler = scheduler;
    this.executor = executor;
    this.obligations = obligations;
    this.admission = admission;
    this.transactions = transactions;
  }

  @Override
  public PollingRegistrationResult handle() {
    var signals = dispatch.getRecovery().handle();
    try {
      var missing = scheduler.scheduleRecovery(executor, Window::new);
      return new PollingRegistrationResult(
          () -> {
            try {
              missing.close();
            } finally {
              signals.close();
            }
          });
    } catch (RuntimeException failure) {
      signals.close();
      throw failure;
    }
  }

  private final class Window implements BooleanSupplier {
    private Optional<Instant> cutoff = Optional.empty();

    @Override
    public boolean getAsBoolean() {
      if (cutoff.isEmpty()) {
        cutoff = transactions.transact(obligations::startMissingReconciliationRecovery);
      }
      if (cutoff.isEmpty()) return false;
      var command = new RecoverDeletions(BATCH_SIZE, Optional.empty(), cutoff);
      return transactions.transact(() -> admission.handle(command)) == BATCH_SIZE;
    }
  }
}
