package com.discordia.bis.application.usecase.task.dispatchBrokerTask;

import com.discordia.bis.application.model.valueObject.BrokerTaskFlow;
import com.discordia.bis.application.model.valueObject.TaskClaim;
import com.discordia.bis.application.port.out.BrokerTaskDispatchRepository;
import com.discordia.bis.application.port.out.BrokerTaskSignalPublisher;
import com.discordia.bis.application.port.out.PeriodicScheduler;
import com.discordia.bis.application.port.out.TaskExecutor;
import java.time.Duration;
import java.util.UUID;
import java.util.function.Consumer;
import lombok.Getter;

/** Compone las operaciones de despacho, recuperación y ejecución para un grupo de tareas. */
@Getter
public abstract class BrokerTaskDispatch {
  private final WakeBrokerTaskUseCase wake;
  private final ScheduleBrokerTaskRecoveryUseCase recovery;
  private final ExecuteBrokerTaskUseCase execution;

  protected BrokerTaskDispatch(
      BrokerTaskDispatchRepository tasks,
      BrokerTaskSignalPublisher publisher,
      Consumer<TaskClaim> work,
      BrokerTaskFlow flow,
      PeriodicScheduler scheduler,
      TaskExecutor executor,
      Duration lease) {
    var signals = new BrokerTaskSignals(tasks, publisher, flow);
    var wakeUp = new WakeBrokerTaskUseCaseImpl(signals, scheduler, executor, flow);
    wake = wakeUp;
    recovery = new ScheduleBrokerTaskRecoveryUseCaseImpl(tasks, scheduler, executor, wakeUp, flow);
    execution =
        new ExecuteBrokerTaskUseCaseImpl(
            tasks, signals, work, flow, flow.name() + '-' + UUID.randomUUID(), lease);
  }
}
