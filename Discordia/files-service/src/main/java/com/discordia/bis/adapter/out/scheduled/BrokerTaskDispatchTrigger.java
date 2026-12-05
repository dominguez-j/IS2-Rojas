package com.discordia.bis.adapter.out.scheduled;

import com.discordia.bis.application.model.valueObject.BrokerTaskFlow;
import com.discordia.bis.application.result.PollingRegistrationResult;
import jakarta.annotation.PreDestroy;
import java.util.UUID;
import java.util.function.Consumer;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.springframework.transaction.event.TransactionalEventListener;

/** Despierta un grupo después del commit y conserva el registro de su respaldo. */
@RequiredArgsConstructor(access = AccessLevel.PROTECTED)
public abstract class BrokerTaskDispatchTrigger {
  private final BrokerTaskFlow flow;
  private final Consumer<UUID> wake;
  private final PollingRegistrationResult recovery;

  @TransactionalEventListener
  public final void taskCommitted(BrokerTaskAdmitted task) {
    if (task.flow() == flow) wake.accept(task.taskId());
  }

  @PreDestroy
  public final void close() {
    recovery.close();
  }
}
