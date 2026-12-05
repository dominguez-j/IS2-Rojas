package com.discordia.bis.application.port.out;

import com.discordia.bis.application.model.valueObject.TaskClaim;
import com.discordia.bis.application.model.valueObject.TaskKind;
import com.discordia.bis.application.model.valueObject.WorkerTask;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Tareas PostgreSQL recuperables. SKIP LOCKED reparte reclamos y tokens protegen commits; no
 * cancelan I/O externa.
 */
public interface TaskRepository {
  /**
   * Consulta una reserva RUNNING vigente sin prolongarla ni adquirir un lock durable.
   *
   * @param taskId identificador no nulo de tarea
   * @param token token no nulo del reclamo
   * @return tarea si conserva token y plazo; vacío si el reclamo es obsoleto
   */
  Optional<WorkerTask> getByIdAndTokenIfOwned(UUID taskId, UUID token);

  /**
   * Consulta la tarea sin comprobar su reserva.
   *
   * @param taskId identificador no nulo de tarea
   * @return estado existente o vacío; no autoriza efectos externos
   */
  Optional<WorkerTask> getById(UUID taskId);

  /**
   * Inserta clave única, payload JSON objeto y fecha a microsegundos. Duplicado idéntico no
   * reinicia estado/contador; misma clave con datos distintos falla.
   *
   * @param key clave estable no vacía que identifica la tarea
   * @param kind tipo de tarea no nulo
   * @param payload objeto JSON válido no vacío
   * @param scheduledAt fecha mínima UTC no nula, persistida a microsegundos
   * @return true si insertó; false si existía idéntica
   */
  boolean enqueueTask(String key, TaskKind kind, String payload, Instant scheduledAt);

  /**
   * Inserta una tarea READY conservando un presupuesto técnico ya registrado. Un duplicado idéntico
   * conserva su estado, contador y próximo intento actuales.
   *
   * @param key clave estable no vacía
   * @param kind tipo no nulo
   * @param payload objeto JSON interno
   * @param scheduledAt fecha original normalizada
   * @param technicalFailures fallos previos, de cero a cuatro
   * @param nextAttemptAt fecha no anterior a scheduledAt
   * @return true si insertó; false si existía idéntica
   * @throws com.discordia.bis.application.exception.InvalidTaskParameters si los datos son
   *     inválidos
   */
  boolean enqueueTask(
      String key,
      TaskKind kind,
      String payload,
      Instant scheduledAt,
      int technicalFailures,
      Instant nextAttemptAt);

  /**
   * Con capacidad positiva, dueño no vacío y reserva positiva, reclama tareas vencidas o reservas
   * expiradas. Usa reloj PostgreSQL y guarda RUNNING/token antes de retornar; libera locks al
   * commit. Un conjunto de tipos vacío no reclama.
   *
   * @param kinds conjunto no nulo de tipos admitidos, sin elementos nulos
   * @param capacity máximo positivo de reclamos, respaldado por permisos locales disponibles
   * @param owner identificador no vacío de la instancia que reclama
   * @param lease duración de reserva positiva, al menos un milisegundo
   * @return hasta capacity reclamos
   */
  List<TaskClaim> claimTasksWithKind(
      Set<TaskKind> kinds, int capacity, String owner, Duration lease);

  /**
   * Reclama la tarea indicada si corresponde al tipo y ya es elegible.
   *
   * @param id identidad persistida
   * @param kind tipo esperado
   * @param owner dueño de la reserva
   * @param lease duración positiva
   * @return reclamo vigente o vacío si no se pudo adquirir
   */
  Optional<TaskClaim> claimTask(UUID id, TaskKind kind, String owner, Duration lease);

  /**
   * Adquiere una ventana de recuperación de 12 h usando el reloj de la base.
   *
   * @param kind grupo que se recupera
   * @return inicio durable de la ventana o vacío si otra réplica la obtuvo
   */
  Optional<Instant> startDispatchRecovery(TaskKind kind);

  /**
   * Reclama una tarea elegible al inicio de la ventana, omitiendo filas bloqueadas.
   *
   * @param kind tipo de trabajo recuperable
   * @param cutoff inicio de la ventana
   * @param owner dueño de la reserva
   * @param lease duración positiva
   * @return reclamo vigente o vacío cuando no quedan tareas disponibles en la ventana
   */
  Optional<TaskClaim> claimRecoveryTask(
      TaskKind kind, Instant cutoff, String owner, Duration lease);

  /**
   * Termina y libera reserva solo para RUNNING con token y plazo vigentes.
   *
   * @param taskId ID no nulo de la tarea
   * @param token token no nulo asignado al reclamo
   * @return true si actualizó; false si perdió el reclamo
   */
  boolean markTaskCompleted(UUID taskId, UUID token);

  /**
   * Con duración de al menos un milisegundo extiende desde reloj PostgreSQL una reserva todavía
   * vigente.
   *
   * @param taskId ID no nulo de la tarea
   * @param token token no nulo asignado al reclamo
   * @param lease duración de reserva positiva, al menos un milisegundo
   * @return true si renovó; false si el reclamo no aplica
   */
  boolean extendTokenDurationForTask(UUID taskId, UUID token, Duration lease);

  /**
   * Con token vigente registra fallos y libera reserva. Al quinto fallo, PUBLISH_OUTBOX permanece
   * READY con backoff y el próximo fallo inaugura otro ciclo. Para los demás tipos, el quinto fallo
   * marca EXHAUSTED.
   *
   * @param taskId ID no nulo de la tarea
   * @param token token no nulo asignado al reclamo
   * @return true si registró; false si el reclamo no aplica
   */
  boolean recordFailure(UUID taskId, UUID token);
}
