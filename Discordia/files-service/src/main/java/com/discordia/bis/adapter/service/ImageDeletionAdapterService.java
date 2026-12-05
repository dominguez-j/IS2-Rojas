package com.discordia.bis.adapter.service;

import com.discordia.bis.application.model.valueObject.DeletionRequest;
import com.discordia.bis.application.model.valueObject.TaskClaim;
import com.discordia.bis.application.result.DeletionAdmissionResult;
import com.discordia.bis.application.result.DeletionResult;
import com.discordia.bis.application.result.PollingRegistrationResult;
import com.discordia.bis.application.result.TaskClaimsResult;
import java.time.Duration;
import java.util.UUID;

/**
 * Delegador a {@link com.discordia.bis.application.port.in.ImageDeletionApplicationService}.
 * Conserva precondiciones, resultados y excepciones; no agrega ACK, hilos, transacciones ni reglas.
 */
public interface ImageDeletionAdapterService {
  /**
   * Solicita despachar la reconciliación después de admitirla.
   *
   * @param taskId identidad durable de la tarea
   * @throws java.util.NoSuchElementException si el despacho está desactivado
   */
  void wakeReconciliation(UUID taskId);

  /**
   * Ejecuta la reconciliación reclamada por identidad o confirma una entrega sucesora.
   *
   * @param taskId identidad durable, con capacidad de ejecución previamente reservada
   * @throws RuntimeException si falla la coordinación o la confirmación de la sucesora
   */
  void executeReconciliation(UUID taskId);

  /**
   * Programa la recuperación de señales y el barrido focalizado de obligaciones sin tarea.
   *
   * @return registro cancelable propiedad del invocador
   * @throws java.util.NoSuchElementException si el despacho está desactivado
   */
  PollingRegistrationResult startReconciliationRecovery();

  /**
   * Solicita despachar una baja de emoji tras el commit de admisión.
   *
   * @param taskId identidad durable de la tarea
   * @throws java.util.NoSuchElementException si el modo está deshabilitado
   */
  void wakeEmojiDeletion(UUID taskId);

  /**
   * Procesa la entrega interna de emoji con capacidad local ya reservada.
   *
   * @param taskId identidad durable de la tarea
   * @throws RuntimeException si falla la ejecución o la confirmación de una señal sucesora
   */
  void executeEmojiDeletion(UUID taskId);

  /**
   * Programa el respaldo de señales de bajas de emojis.
   *
   * @return registro cancelable propiedad del invocador
   * @throws java.util.NoSuchElementException si el modo está deshabilitado
   */
  PollingRegistrationResult startEmojiDeletionRecovery();

  /**
   * Solicita despachar una baja de ícono de servidor tras el commit de admisión.
   *
   * @param taskId identidad durable de la tarea
   * @throws java.util.NoSuchElementException si el modo está deshabilitado
   */
  void wakeServerIconDeletion(UUID taskId);

  /**
   * Procesa la entrega interna de ícono de servidor con capacidad local ya reservada.
   *
   * @param taskId identidad durable de la tarea
   * @throws RuntimeException si falla la ejecución o la confirmación de una señal sucesora
   */
  void executeServerIconDeletion(UUID taskId);

  /**
   * Programa el respaldo de señales de bajas de íconos de servidor.
   *
   * @return registro cancelable propiedad del invocador
   * @throws java.util.NoSuchElementException si el modo está deshabilitado
   */
  PollingRegistrationResult startServerIconDeletionRecovery();

  /**
   * Solicita despachar una baja de avatar después de su commit.
   *
   * @param taskId identidad durable de la tarea
   * @throws java.util.NoSuchElementException si el modo está deshabilitado
   */
  void wakeAvatarDeletion(UUID taskId);

  /**
   * Ejecuta la entrega por identidad con un permiso local ya reservado.
   *
   * @param taskId identidad durable de la tarea
   * @throws RuntimeException si no se pudo verificar el cierre o confirmar una entrega diferida
   */
  void executeAvatarDeletion(UUID taskId);

  /**
   * Programa el respaldo periódico de las señales de baja de avatar.
   *
   * @return registro cancelable propiedad del invocador
   * @throws java.util.NoSuchElementException si el modo está deshabilitado
   */
  PollingRegistrationResult startAvatarDeletionRecovery();

  /**
   * Guarda cancelación, obligación, inbox y tarea atómicamente antes de permitir ACK. La ejecución
   * queda a cargo del consumidor de bajas. Un duplicado conserva los contadores.
   *
   * @param request solicitud validada, no nula
   * @return admisión nueva o duplicada
   */
  DeletionAdmissionResult admit(DeletionRequest request);

  /**
   * Reserva tareas DELETE/RECONCILE vencidas en PostgreSQL hasta la capacidad indicada; no las
   * ejecuta.
   *
   * @param capacity máximo positivo de reclamos, respaldado por permisos locales disponibles
   * @param owner identificador no vacío de la instancia que reclama
   * @param lease duración de reserva positiva, al menos un milisegundo
   * @return lote acotado de reclamos; puede estar vacío
   */
  TaskClaimsResult claimAvailable(int capacity, String owner, Duration lease);

  /**
   * Con token vigente instala marcadores en ambos buckets, limpia generaciones autorizadas y
   * consolida cierre/outbox. GCS queda fuera de transacción; un token perdido no permite confirmar
   * base.
   *
   * @param claim reclamo no nulo con identidad, tipo, payload y token
   * @return COMPLETED si consolidó, STALE si perdió el reclamo, RETRY ante fallo técnico
   */
  DeletionResult delete(TaskClaim claim);

  /**
   * Crea RECONCILE para obligaciones ACTIVE vencidas sin tareas READY/RUNNING. Límite entre 1 y
   * 1000. No recorre buckets ni reactiva ciclos EXHAUSTED.
   *
   * @param limit máximo de obligaciones a revisar, entre 1 y 1000
   * @return cantidad de tareas creadas
   */
  int recover(int limit);
}
