package com.discordia.bis.application.port.out;

import com.discordia.bis.application.model.valueObject.DeletionObligation;
import com.discordia.bis.application.model.valueObject.DeletionRequest;
import com.discordia.bis.application.model.valueObject.DeletionResult;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Obligación durable de baja; mutaciones y locks requieren la transacción del caso de uso. */
public interface DeletionObligationRepository {
  /**
   * Bloquea una obligación existente y comprueba que conserva upload, motivo y fecha mínima.
   *
   * @param request solicitud recibida y validada
   * @return obligación bloqueada o vacío si todavía no existe
   * @throws com.discordia.bis.application.exception.MessageConflict si cambia su identidad
   */
  Optional<DeletionObligation> getLocked(DeletionRequest request);

  /**
   * Lee el estado durable actualizado; no adquiere el lock de la carga.
   *
   * @param deletionId identificador no nulo; el llamador bloquea la carga si necesita exclusión
   * @return obligación existente o vacío
   */
  Optional<DeletionObligation> getById(UUID deletionId);

  /**
   * Bloquea bajas activas sin trabajo READY/RUNNING ni reconciliación del mismo ciclo.
   *
   * @param uploadId carga conocida que se busca, incluso antes de su fecha mínima, o vacío para
   *     barrer
   * @param cutoff corte UTC para el barrido, o vacío para usar el reloj de la sentencia
   * @param limit máximo positivo de obligaciones a recuperar
   * @return lote acotado bloqueado hasta el cierre de la transacción
   */
  List<DeletionObligation> lockRecoverable(
      Optional<UUID> uploadId, Optional<Instant> cutoff, int limit);

  /**
   * Reserva una ventana de búsqueda de obligaciones sin tarea compartida entre réplicas.
   *
   * @return corte de PostgreSQL o vacío si la ventana aún no está disponible
   */
  Optional<Instant> startMissingReconciliationRecovery();

  /**
   * Consolida la baja con el reloj de persistencia y obtiene su confirmación.
   *
   * @param deletionId obligación existente cuya carga está bloqueada por el llamador
   * @return resultado actualizado, o vacío si no existe; no publica en el broker
   */
  Optional<DeletionResult> markCompletedAndGet(UUID deletionId);

  /**
   * Marca EXHAUSTED una obligación ACTIVE; conserva los demás estados.
   *
   * @param deletionId obligación existente cuya carga está bloqueada
   * @throws com.discordia.bis.application.exception.MessageConflict si no existe
   */
  void exhaustObligationByIdOrFail(UUID deletionId);

  /**
   * Inserta una obligación ACTIVE con la familia de ubicaciones conocida al admitirla.
   *
   * @param request solicitud nueva validada; requiere exclusión sobre su carga
   * @param familyLocations array JSON de ubicaciones internas calculado por aplicación
   * @return obligación persistida, incluyendo ubicaciones internas
   */
  DeletionObligation saveAndGet(DeletionRequest request, String familyLocations);

  /**
   * Actualiza estado y último número de solicitud; conserva identidad y ubicaciones admitidas.
   *
   * @param request obligación existente cuya carga está bloqueada
   * @throws com.discordia.bis.application.exception.MessageConflict si no existe
   */
  void save(DeletionObligation request);
}
