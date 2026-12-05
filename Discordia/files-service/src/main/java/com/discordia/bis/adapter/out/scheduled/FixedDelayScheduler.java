package com.discordia.bis.adapter.out.scheduled;

import com.discordia.bis.adapter.out.logging.FailureDiagnostics;
import com.discordia.bis.application.exception.InvalidTaskParameters;
import com.discordia.bis.application.port.out.ConfigVault;
import com.discordia.bis.application.port.out.PeriodicScheduler;
import com.discordia.bis.application.port.out.TaskExecutor;
import jakarta.annotation.PreDestroy;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Component;

/** Un hilo tradicional compartido para disparadores cortos; los trabajos I/O usan otro pool. */
@Slf4j
@Component
@ConditionalOnExpression(
    ConfigVault.OUTBOX_FLOWS + " || ${bis.message-upload.cleanup.enabled:false}")
public final class FixedDelayScheduler
    implements PeriodicScheduler, SmartInitializingSingleton, AutoCloseable {
  private static final Duration RECOVERY_PERIOD = Duration.ofHours(12);
  private final ScheduledThreadPoolExecutor scheduler = new ScheduledThreadPoolExecutor(1);
  private final List<RecoveryGroup> recoveryGroups = new CopyOnWriteArrayList<>();
  private final Deque<RecoveryTurn> recoveryTurns = new ArrayDeque<>();
  private boolean recoveryRunning;

  private record RecoveryGroup(TaskExecutor executor, Supplier<BooleanSupplier> begin) {}

  private record RecoveryTurn(RecoveryGroup group, BooleanSupplier batch) {}

  public FixedDelayScheduler() {
    scheduler.setRemoveOnCancelPolicy(true);
    scheduler.setExecuteExistingDelayedTasksAfterShutdownPolicy(false);
    scheduler.setContinueExistingPeriodicTasksAfterShutdownPolicy(false);
  }

  @Override
  public Registration schedule(Runnable task, Duration period) {
    if (task == null || period == null || period.toMillis() < 1) throw new InvalidTaskParameters();
    var future =
        scheduler.scheduleWithFixedDelay(
            () -> run(task), 0, period.toMillis(), TimeUnit.MILLISECONDS);
    return () -> future.cancel(false);
  }

  @Override
  public Registration scheduleRecovery(TaskExecutor executor, Supplier<BooleanSupplier> begin) {
    var group = new RecoveryGroup(executor, begin);
    recoveryGroups.add(group);
    return () -> recoveryGroups.remove(group);
  }

  @Override
  public void afterSingletonsInstantiated() {
    if (!recoveryGroups.isEmpty()) schedule(this::beginRecovery, RECOVERY_PERIOD);
  }

  private void beginRecovery() {
    if (recoveryRunning) return;
    recoveryGroups.forEach(
        group -> recoveryTurns.addLast(new RecoveryTurn(group, group.begin().get())));
    recoveryRunning = true;
    advanceRecovery();
  }

  private void advanceRecovery() {
    int turns = recoveryTurns.size();
    while (turns-- > 0) {
      var turn = recoveryTurns.removeFirst();
      if (!recoveryGroups.contains(turn.group())) continue;
      try (var capacity = turn.group().executor().reserve()) {
        if (capacity.size() == 0) {
          recoveryTurns.addLast(turn);
          continue;
        }
        capacity.execute(() -> executeRecoveryBatch(turn));
        return;
      } catch (RuntimeException failure) {
        logCallbackFailure(failure);
      }
    }
    if (recoveryTurns.isEmpty()) recoveryRunning = false;
    else continueRecovery(this::advanceRecovery, 1000);
  }

  private void executeRecoveryBatch(RecoveryTurn turn) {
    boolean more = false;
    try {
      more = turn.batch().getAsBoolean();
    } catch (RuntimeException failure) {
      logCallbackFailure(failure);
    } finally {
      boolean hasMore = more;
      continueRecovery(
          () -> {
            if (hasMore) recoveryTurns.addLast(turn);
            advanceRecovery();
          },
          0);
    }
  }

  private void continueRecovery(Runnable callback, long delayMillis) {
    try {
      scheduler.schedule(callback, delayMillis, TimeUnit.MILLISECONDS);
    } catch (RejectedExecutionException closed) {
      // El cierre descarta el cursor local. La siguiente ventana vuelve a consultar la base.
    }
  }

  @Override
  public synchronized boolean scheduleOnce(Runnable task, Duration delay) {
    if (task == null || delay == null || delay.isNegative()) throw new InvalidTaskParameters();
    if (scheduler.getQueue().size() >= 1024) return false;
    try {
      scheduler.schedule(() -> run(task), delay.toMillis(), TimeUnit.MILLISECONDS);
      return true;
    } catch (RejectedExecutionException closed) {
      return false;
    }
  }

  private void run(Runnable task) {
    try {
      task.run();
    } catch (RuntimeException failure) {
      logCallbackFailure(failure);
    }
  }

  private void logCallbackFailure(RuntimeException failure) {
    var entry =
        log.atWarn()
            .addKeyValue("event.action", "task.schedule")
            .addKeyValue("error.code", "PERIODIC_TASK_FAILED")
            .addKeyValue("error.type", failure.getClass().getSimpleName());
    FailureDiagnostics.describe(failure).forEach(entry::addKeyValue);
    entry.log("Periodic callback failed; the schedule remains active for the next cycle");
  }

  @PreDestroy
  @Override
  public void close() {
    scheduler.shutdown();
    try {
      if (!scheduler.awaitTermination(15, TimeUnit.SECONDS)) scheduler.shutdownNow();
    } catch (InterruptedException failure) {
      scheduler.shutdownNow();
      Thread.currentThread().interrupt();
    }
  }
}
