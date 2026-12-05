package com.discordia.bis.application.command.deletion.claimDeletionTasks;

import com.discordia.bis.application.result.TaskClaimsResult;

/** Reclamo de tareas DELETE/RECONCILE. */
public interface ClaimDeletionTasksHandler {
  /**
   * Con capacidad positiva y reserva válida, reclama un lote PostgreSQL sin ejecutar GCS.
   *
   * @param command entrada validada de la operación, no nula
   * @return lote de reclamos
   */
  TaskClaimsResult handle(ClaimDeletionTasks command);
}
