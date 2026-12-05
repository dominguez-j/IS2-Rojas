package com.discordia.bis.application.usecase.outbox.dispatchOutbox;

import com.discordia.bis.application.port.out.PeriodicScheduler;

/** Programa la recuperación de tareas de outbox pendientes. */
public interface ScheduleOutboxRecoveryUseCase {
  /**
   * @return registro cancelable propiedad del invocador
   */
  PeriodicScheduler.Registration handle();
}
