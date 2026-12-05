package com.discordia.bis.application.usecase.deletion.recoverReconciliation;

import com.discordia.bis.application.result.PollingRegistrationResult;

/** Programa la recuperación de señales existentes y de obligaciones sin tarea. */
public interface ScheduleReconciliationRecoveryUseCase {
  /**
   * Inicia ambos respaldos. Si falla el segundo registro, cancela el primero.
   *
   * @return registro cancelable propiedad del invocador
   * @throws RuntimeException si no puede registrar ambos respaldos
   */
  PollingRegistrationResult handle();
}
