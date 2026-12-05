package com.discordia.bis.application.usecase.task.dispatchBrokerTask;

import com.discordia.bis.application.model.valueObject.BrokerTaskFlow;
import com.discordia.bis.application.port.out.BrokerTaskDispatchRepository;
import com.discordia.bis.application.port.out.BrokerTaskSignalPublisher;
import java.time.Duration;
import java.util.UUID;
import lombok.RequiredArgsConstructor;

/** Publica y registra la señal confirmada de una tarea que sigue pendiente. */
@RequiredArgsConstructor
final class BrokerTaskSignals {
  static final Duration MAXIMUM_DELAY = Duration.ofHours(12);
  static final Duration CONTENTION_DELAY = Duration.ofSeconds(1);

  private final BrokerTaskDispatchRepository tasks;
  private final BrokerTaskSignalPublisher publisher;
  private final BrokerTaskFlow flow;

  void publishIfPending(UUID taskId, Duration minimum) {
    publishIfPending(taskId, minimum, () -> {});
  }

  void publishIfPending(UUID taskId, Duration minimum, Runnable onImmediateConfirm) {
    tasks
        .pendingDelay(flow, taskId)
        .ifPresent(
            pending -> {
              var delay = pending.compareTo(minimum) < 0 ? minimum : pending;
              publisher.publishTaskSignal(
                  flow, taskId, delay.compareTo(MAXIMUM_DELAY) > 0 ? MAXIMUM_DELAY : delay);
              if (delay.isZero()) onImmediateConfirm.run();
              tasks.confirmBrokerTaskDispatch(taskId);
            });
  }
}
