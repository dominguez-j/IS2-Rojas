package com.discordia.bis.application.usecase.task.dispatchBrokerTask;

import com.discordia.bis.application.model.valueObject.RecoveryTaskTiming;
import java.time.Duration;
import lombok.extern.slf4j.Slf4j;

/** Registra despachos del respaldo que superan el umbral de elegibilidad. */
@Slf4j
public final class RecoveryDispatchLog {
  private static final Duration WARNING_AGE = Duration.ofMinutes(15);

  private RecoveryDispatchLog() {}

  public static void warnIfDelayed(String flow, RecoveryTaskTiming task) {
    var registered = Duration.between(task.createdAt(), task.observedAt());
    var eligible = Duration.between(task.eligibleAt(), task.observedAt());
    if (registered.compareTo(WARNING_AGE) >= 0 && eligible.compareTo(WARNING_AGE) >= 0) {
      log.atWarn()
          .addKeyValue("event.action", "task.recovery.dispatched")
          .addKeyValue("error.code", "TASK_RECOVERY_DELAYED")
          .addKeyValue("labels.workflow", flow)
          .addKeyValue("task_id", task.taskId())
          .addKeyValue("labels.task_age_ms", registered.toMillis())
          .addKeyValue("labels.eligible_age_ms", eligible.toMillis())
          .log("Recovery dispatched an overdue task");
    }
  }
}
