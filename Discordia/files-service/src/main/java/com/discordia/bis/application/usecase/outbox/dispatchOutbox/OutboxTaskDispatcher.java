package com.discordia.bis.application.usecase.outbox.dispatchOutbox;

import com.discordia.bis.application.model.valueObject.TaskClaim;
import com.discordia.bis.application.model.valueObject.TaskKind;
import com.discordia.bis.application.port.out.PeriodicScheduler;
import com.discordia.bis.application.port.out.TaskExecutor;
import com.discordia.bis.application.port.out.TaskRepository;
import com.discordia.bis.application.usecase.outbox.publishPendingEvent.PublishPendingEventUseCase;
import com.discordia.bis.application.usecase.task.dispatchBrokerTask.RecoveryDispatchLog;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import lombok.extern.slf4j.Slf4j;

/** Dispatches durable publication tasks outside the transaction that enqueued them. */
@Slf4j
final class OutboxTaskDispatcher {
  private static final TaskKind KIND = TaskKind.PUBLISH_OUTBOX;
  private static final Duration CAPACITY_DELAY = Duration.ofMillis(250);
  private static final Duration RETRY_CLAIM_DELAY = Duration.ofMillis(250);

  private final TaskRepository tasks;
  private final PublishPendingEventUseCase publication;
  private final PeriodicScheduler scheduler;
  private final TaskExecutor executor;
  private final Duration lease;
  private final String owner = "outbox-dispatch-" + UUID.randomUUID();

  OutboxTaskDispatcher(
      TaskRepository tasks,
      PublishPendingEventUseCase publication,
      PeriodicScheduler scheduler,
      TaskExecutor executor,
      Duration lease) {
    this.tasks = tasks;
    this.publication = publication;
    this.scheduler = scheduler;
    this.executor = executor;
    this.lease = lease;
  }

  void wake(UUID taskId) {
    schedule(taskId, Duration.ZERO, false);
  }

  private void schedule(UUID taskId, Duration delay, boolean recheckIfUnclaimed) {
    if (!scheduler.scheduleOnce(
        () -> submit(() -> claimAndPublish(taskId, recheckIfUnclaimed)), delay)) {
      log.atWarn()
          .addKeyValue("error.code", "OUTBOX_WAKE_NOT_SCHEDULED")
          .addKeyValue("task_id", taskId)
          .log("Publication task remains available for durable recovery");
    }
  }

  private void claimAndPublish(UUID taskId, boolean recheckIfUnclaimed) {
    var claim = tasks.claimTask(taskId, KIND, owner, lease);
    if (claim.isPresent()) {
      publish(claim.orElseThrow());
    } else if (recheckIfUnclaimed) {
      // The local timer can fire before PostgreSQL considers the persisted backoff elapsed.
      schedule(taskId, RETRY_CLAIM_DELAY, false);
    }
  }

  private void submit(Runnable work) {
    try (var capacity = executor.reserve()) {
      if (capacity.size() > 0) {
        capacity.execute(work);
      } else if (!scheduler.scheduleOnce(() -> submit(work), CAPACITY_DELAY)) {
        log.atWarn()
            .addKeyValue("error.code", "OUTBOX_DISPATCH_CAPACITY_UNAVAILABLE")
            .log("Publication work remains available for durable recovery");
      }
    }
  }

  PeriodicScheduler.Registration registerRecovery() {
    return scheduler.scheduleRecovery(executor, Window::new);
  }

  private final class Window implements BooleanSupplier {
    private Optional<Instant> cutoff = Optional.empty();

    @Override
    public boolean getAsBoolean() {
      if (cutoff.isEmpty()) cutoff = tasks.startDispatchRecovery(KIND);
      if (cutoff.isEmpty()) return false;
      var claim = tasks.claimRecoveryTask(KIND, cutoff.orElseThrow(), owner, lease);
      if (claim.isEmpty()) return false;
      var work = claim.orElseThrow();
      work.recoveryTiming()
          .ifPresent(timing -> RecoveryDispatchLog.warnIfDelayed(KIND.name(), timing));
      publish(work);
      return true;
    }
  }

  private void publish(TaskClaim claim) {
    publication
        .handle(claim)
        .retryDelay()
        .ifPresent(delay -> schedule(claim.taskId(), delay, true));
  }
}
