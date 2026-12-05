package com.discordia.bis.application.usecase.task.dispatchBrokerTask;

import com.discordia.bis.application.model.valueObject.BrokerTaskFlow;
import com.discordia.bis.application.model.valueObject.TaskClaim;
import com.discordia.bis.application.port.out.BrokerTaskDispatchRepository;
import java.time.Duration;
import java.util.UUID;
import java.util.function.Consumer;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
final class ExecuteBrokerTaskUseCaseImpl implements ExecuteBrokerTaskUseCase {
  private final BrokerTaskDispatchRepository tasks;
  private final BrokerTaskSignals signals;
  private final Consumer<TaskClaim> work;
  private final BrokerTaskFlow flow;
  private final String owner;
  private final Duration lease;

  @Override
  public void handle(UUID taskId) {
    tasks.claimBrokerTask(flow, taskId, owner, lease).ifPresent(work);
    signals.publishIfPending(taskId, BrokerTaskSignals.CONTENTION_DELAY);
  }
}
