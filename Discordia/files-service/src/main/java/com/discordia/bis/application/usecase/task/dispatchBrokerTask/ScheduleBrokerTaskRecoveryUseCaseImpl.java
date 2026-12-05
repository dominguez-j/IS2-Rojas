package com.discordia.bis.application.usecase.task.dispatchBrokerTask;

import com.discordia.bis.application.model.valueObject.BrokerTaskFlow;
import com.discordia.bis.application.port.out.BrokerTaskDispatchRepository;
import com.discordia.bis.application.port.out.PeriodicScheduler;
import com.discordia.bis.application.port.out.TaskExecutor;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
final class ScheduleBrokerTaskRecoveryUseCaseImpl implements ScheduleBrokerTaskRecoveryUseCase {
  private final BrokerTaskDispatchRepository tasks;
  private final PeriodicScheduler scheduler;
  private final TaskExecutor executor;
  private final WakeBrokerTaskUseCaseImpl wake;
  private final BrokerTaskFlow flow;

  @Override
  public PeriodicScheduler.Registration handle() {
    return scheduler.scheduleRecovery(executor, Window::new);
  }

  private final class Window implements BooleanSupplier {
    private Optional<Instant> cutoff = Optional.empty();
    private Optional<UUID> after = Optional.empty();

    @Override
    public boolean getAsBoolean() {
      if (cutoff.isEmpty()) cutoff = tasks.startBrokerTaskRecovery(flow);
      if (cutoff.isEmpty()) return false;
      var page = tasks.brokerTaskRecoveryPage(flow, cutoff.orElseThrow(), after);
      if (page.isEmpty()) return false;
      for (var task : page) {
        if (Thread.currentThread().isInterrupted()) return false;
        wake.publish(task.taskId(), 0, () -> RecoveryDispatchLog.warnIfDelayed(flow.name(), task));
      }
      after = Optional.of(page.getLast().taskId());
      return true;
    }
  }
}
