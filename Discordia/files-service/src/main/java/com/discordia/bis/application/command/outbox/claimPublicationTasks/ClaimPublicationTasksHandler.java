package com.discordia.bis.application.command.outbox.claimPublicationTasks;

import com.discordia.bis.application.result.TaskClaimsResult;

/** Reclamo exclusivo de PUBLISH_OUTBOX. */
public interface ClaimPublicationTasksHandler {
  /**
   * Con capacidad positiva y reserva válida, guarda lote de reclamos antes de ejecutar
   * publicaciones.
   *
   * @param command entrada validada de la operación, no nula
   * @return lote de reclamos
   */
  TaskClaimsResult handle(ClaimPublicationTasks command);
}
