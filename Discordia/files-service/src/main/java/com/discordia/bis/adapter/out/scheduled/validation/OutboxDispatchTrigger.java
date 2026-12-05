package com.discordia.bis.adapter.out.scheduled.validation;

import com.discordia.bis.adapter.service.OutboxPublicationAdapterService;
import com.discordia.bis.application.port.out.ConfigVault;
import com.discordia.bis.application.result.PollingRegistrationResult;
import jakarta.annotation.PreDestroy;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/** Wakes the local publisher only once its task is durably committed. */
@Component
@ConditionalOnExpression(ConfigVault.OUTBOX_EVENT_DISPATCH)
public final class OutboxDispatchTrigger {
  private final OutboxPublicationAdapterService dispatch;
  private final PollingRegistrationResult recovery;

  public OutboxDispatchTrigger(OutboxPublicationAdapterService dispatch) {
    this.dispatch = dispatch;
    this.recovery = dispatch.startRecovery();
  }

  @TransactionalEventListener
  public void taskCommitted(OutboxTaskAdmitted task) {
    dispatch.wake(task.taskId());
  }

  @PreDestroy
  public void close() {
    recovery.close();
  }
}
