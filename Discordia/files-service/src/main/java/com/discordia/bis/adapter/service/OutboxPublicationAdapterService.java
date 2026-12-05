package com.discordia.bis.adapter.service;

import com.discordia.bis.application.model.valueObject.TaskClaim;
import com.discordia.bis.application.result.PollingRegistrationResult;
import com.discordia.bis.application.result.PublicationResult;
import com.discordia.bis.application.result.TaskClaimsResult;
import java.time.Duration;
import java.util.UUID;

/**
 * Delegador a {@link com.discordia.bis.application.port.in.OutboxPublicationApplicationService}.
 * Conserva precondiciones, resultados y excepciones; no agrega ACK, hilos, transacciones ni reglas.
 */
public interface OutboxPublicationAdapterService {
  /**
   * Solicita la publicación local de una tarea después del commit que la admitió.
   *
   * @param taskId identidad durable y no nula de la tarea
   * @throws java.util.NoSuchElementException si el despacho por eventos está inactivo
   */
  void wake(UUID taskId);

  /**
   * Registra el respaldo periódico del despacho por eventos.
   *
   * @return registro cancelable, propiedad del invocador
   * @throws java.util.NoSuchElementException si el despacho por eventos está inactivo
   */
  PollingRegistrationResult startRecovery();

  /**
   * Reserva exclusivamente tareas PUBLISH_OUTBOX vencidas en PostgreSQL hasta la capacidad
   * indicada.
   *
   * @param capacity máximo positivo de reclamos, respaldado por permisos locales disponibles
   * @param owner identificador no vacío de la instancia que reclama
   * @param lease duración de reserva positiva, al menos un milisegundo
   * @return lote acotado de reclamos; puede estar vacío
   */
  TaskClaimsResult claimAvailable(int capacity, String owner, Duration lease);

  /**
   * Con reclamo vigente envía el evento persistido y confirma outbox/tarea tras confirmación
   * positiva del broker sin retorno. Una caída entre envío y commit permite republicar el mismo
   * event_id.
   *
   * @param claim reclamo no nulo con identidad, tipo, payload y token
   * @return si aplicó la confirmación durable; false no demuestra ausencia de envío externo
   */
  PublicationResult publish(TaskClaim claim);
}
