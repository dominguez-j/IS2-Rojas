package com.discordia.bis.application.usecase.outbox.claimPublicationTasks;

import com.discordia.bis.application.result.TaskClaimsResult;
import java.time.Duration;

/** Reserva tareas PUBLISH_OUTBOX para la capacidad disponible del publicador. */
public interface ClaimPublicationTasksUseCase {
  /**
   * Reserva tareas PUBLISH_OUTBOX para la capacidad disponible del publicador. La persistencia
   * confirma una operación lógica en una transacción corta. Devuelve los reclamos al invocador.
   *
   * @param availableCapacity máximo positivo respaldado por permisos locales
   * @param workerOwner identificador no vacío del worker
   * @param leaseDuration reserva positiva de al menos un milisegundo
   * @return reclamos reservados; puede estar vacío
   * @throws com.discordia.bis.application.exception.InvalidTaskParameters si la capacidad, el
   *     identificador o la duración de reserva son inválidos
   * @throws RuntimeException si falla la persistencia; no devuelve un lote para despachar
   */
  TaskClaimsResult handle(int availableCapacity, String workerOwner, Duration leaseDuration);
}
