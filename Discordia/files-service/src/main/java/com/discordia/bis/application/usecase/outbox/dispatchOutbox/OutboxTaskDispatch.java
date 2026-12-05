package com.discordia.bis.application.usecase.outbox.dispatchOutbox;

import com.discordia.bis.application.port.out.ConfigVault;
import com.discordia.bis.application.port.out.PeriodicScheduler;
import com.discordia.bis.application.port.out.TaskExecutor;
import com.discordia.bis.application.port.out.TaskRepository;
import com.discordia.bis.application.usecase.outbox.publishPendingEvent.PublishPendingEventUseCase;
import lombok.Getter;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Component;

/** Compone las operaciones del modo poscommit de outbox. */
@Component
@Getter
@ConditionalOnExpression(ConfigVault.OUTBOX_EVENT_DISPATCH)
public final class OutboxTaskDispatch {
  private final WakeOutboxTaskUseCase wake;
  private final ScheduleOutboxRecoveryUseCase recovery;

  public OutboxTaskDispatch(
      TaskRepository tasks,
      PublishPendingEventUseCase publication,
      PeriodicScheduler scheduler,
      @Qualifier("outboxTaskExecutor") TaskExecutor executor,
      ConfigVault config) {
    var dispatcher =
        new OutboxTaskDispatcher(tasks, publication, scheduler, executor, config.outboxLease());
    wake = dispatcher::wake;
    recovery = new ScheduleOutboxRecoveryUseCaseImpl(dispatcher);
  }
}
