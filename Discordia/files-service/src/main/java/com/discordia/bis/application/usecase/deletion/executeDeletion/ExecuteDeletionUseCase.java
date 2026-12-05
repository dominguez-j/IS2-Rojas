package com.discordia.bis.application.usecase.deletion.executeDeletion;

import com.discordia.bis.application.model.valueObject.TaskClaim;
import com.discordia.bis.application.result.DeletionResult;

/**
 * Ejecuta una baja reclamada: instala marcadores, renueva la reserva, limpia versiones y confirma.
 */
public interface ExecuteDeletionUseCase {
  /**
   * Ejecuta una baja reclamada: instala marcadores, renueva la reserva, limpia versiones y
   * confirma. Las llamadas a GCS no mantienen una transacción de base abierta.
   * FinalizeDeletionUseCase consolida cierre, inbox, outbox y tarea en una transacción corta. Este
   * caso de uso no publica la confirmación en el broker.
   *
   * @param deletionTaskClaim reclamo no nulo con token y reserva de la tarea DELETE/RECONCILE
   * @return COMPLETED tras consolidar, STALE si perdió la reserva o RETRY ante falla técnica
   * @throws RuntimeException si no se puede registrar el fallo durable
   */
  DeletionResult handle(TaskClaim deletionTaskClaim);
}
