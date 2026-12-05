package com.discordia.bis.application.usecase.task.dispatchBrokerTask;

import com.discordia.bis.application.port.out.PeriodicScheduler;

/** Programa el barrido de señales de un grupo. */
public interface ScheduleBrokerTaskRecoveryUseCase {
  /**
   * @return registro cancelable propiedad de quien inicia el barrido
   */
  PeriodicScheduler.Registration handle();
}
