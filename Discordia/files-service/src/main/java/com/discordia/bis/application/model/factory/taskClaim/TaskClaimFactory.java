package com.discordia.bis.application.model.factory.taskClaim;

import com.discordia.bis.application.model.valueObject.TaskClaim;
import com.discordia.bis.application.model.valueObject.TaskKind;
import java.time.Instant;
import java.util.UUID;

/**
 * Construye reclamos inmutables leídos de la base; conserva invariantes y precisión de
 * microsegundos.
 */
public interface TaskClaimFactory {
  /**
   * Exige identidad, tipo, JSON, token y fecha válidos. Construye el value object sin reservar
   * filas ni ejecutar tareas.
   *
   * @param id ID no nulo de tarea
   * @param kind tipo de tarea no nulo
   * @param payload objeto JSON válido no vacío
   * @param token token no nulo asignado al reclamo
   * @param leaseUntil vencimiento UTC no nulo de la reserva
   * @return reclamo inmutable
   */
  TaskClaim create(UUID id, TaskKind kind, String payload, UUID token, Instant leaseUntil);
}
