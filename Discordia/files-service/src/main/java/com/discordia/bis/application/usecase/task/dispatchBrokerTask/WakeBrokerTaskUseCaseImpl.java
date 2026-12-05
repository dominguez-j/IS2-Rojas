package com.discordia.bis.application.usecase.task.dispatchBrokerTask;

import com.discordia.bis.application.model.valueObject.BrokerTaskFlow;
import com.discordia.bis.application.port.out.ConfigVault;
import com.discordia.bis.application.port.out.PeriodicScheduler;
import com.discordia.bis.application.port.out.TaskExecutor;
import java.time.Duration;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@RequiredArgsConstructor
final class WakeBrokerTaskUseCaseImpl implements WakeBrokerTaskUseCase {
  private final BrokerTaskSignals signals;
  private final PeriodicScheduler scheduler;
  private final TaskExecutor executor;
  private final BrokerTaskFlow flow;

  @Override
  public void handle(UUID taskId) {
    schedule(taskId, 0, Duration.ZERO);
  }

  void publish(UUID taskId, int failures) {
    publish(taskId, failures, () -> {});
  }

  void publish(UUID taskId, int failures, Runnable onImmediateConfirm) {
    try {
      signals.publishIfPending(taskId, Duration.ZERO, onImmediateConfirm);
    } catch (RuntimeException failure) {
      boolean exhausted = failures + 1 == ConfigVault.TECHNICAL_ATTEMPT_LIMIT;
      var entry = exhausted ? log.atError() : log.atWarn();
      entry
          .addKeyValue("task_id", taskId)
          .addKeyValue(
              "error.code",
              flow.name() + (exhausted ? "_DISPATCH_ATTEMPTS_EXHAUSTED" : "_DISPATCH_FAILED"))
          .addKeyValue("error.type", failure.getClass().getSimpleName())
          .log("Task signal could not be recorded as confirmed");
      if (failures + 1 < ConfigVault.TECHNICAL_ATTEMPT_LIMIT) {
        schedule(taskId, failures + 1, Duration.ofSeconds(10L << failures));
      }
    }
  }

  private void schedule(UUID id, int failures, Duration delay) {
    if (!scheduler.scheduleOnce(() -> submit(id, failures), delay)) {
      log.atWarn()
          .addKeyValue("task_id", id)
          .addKeyValue("error.code", flow.name() + "_WAKE_NOT_SCHEDULED")
          .log("Task remains available for durable recovery");
    }
  }

  private void submit(UUID id, int failures) {
    try (var capacity = executor.reserve()) {
      if (capacity.size() > 0) capacity.execute(() -> publish(id, failures));
      else schedule(id, failures, BrokerTaskSignals.CONTENTION_DELAY);
    }
  }
}
