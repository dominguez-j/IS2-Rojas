package com.discordia.bis.application.command.deletion.recoverDeletions;

/** Crea tareas de reconciliación para obligaciones activas sin trabajo pendiente. */
public interface RecoverDeletionsHandler {
  /**
   * Crea tareas de reconciliación para obligaciones activas sin trabajo pendiente. La persistencia
   * debe participar en una transacción corta abierta por el llamador.
   *
   * @param command selección de una carga o un lote de obligaciones
   * @return cantidad de tareas creadas; no reactiva ciclos agotados
   * @throws RuntimeException si falla la persistencia; no confirma tareas nuevas
   */
  int handle(RecoverDeletions command);
}
