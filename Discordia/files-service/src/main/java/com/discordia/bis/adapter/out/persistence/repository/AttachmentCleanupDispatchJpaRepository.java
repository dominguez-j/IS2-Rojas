package com.discordia.bis.adapter.out.persistence.repository;

import com.discordia.bis.adapter.out.persistence.entity.AttachmentCleanupDispatchEntity;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

/** Operaciones atómicas de reserva y transición con reloj PostgreSQL. */
public interface AttachmentCleanupDispatchJpaRepository
    extends JpaRepository<AttachmentCleanupDispatchEntity, UUID> {
  /**
   * Reclama hasta {@code limit} señales para {@code uploadId} o el lote si es nulo, con {@code
   * token}. Devuelve solo las filas reservadas.
   */
  @Query(
      value =
          """
      WITH candidates AS (
        SELECT upload_id FROM message_attachment_cleanup_dispatch
        WHERE next_dispatch_at <= statement_timestamp()
          AND (dispatch_lease_until IS NULL OR dispatch_lease_until <= statement_timestamp())
          AND (execution_lease_until IS NULL OR execution_lease_until <= statement_timestamp())
        AND (CAST(:uploadId AS uuid) IS NULL OR upload_id = :uploadId)
      ORDER BY next_dispatch_at, upload_id LIMIT :limit FOR UPDATE SKIP LOCKED
      )
      UPDATE message_attachment_cleanup_dispatch d
      SET dispatch_token = :token,
          dispatch_lease_until = statement_timestamp() + interval '5 minutes'
      FROM candidates c WHERE d.upload_id = c.upload_id
      RETURNING d.upload_id AS "uploadId", d.dispatch_token AS "dispatchToken", GREATEST(d.eligible_at, d.next_attempt_at) AS "eligibleAt",
                statement_timestamp() AS "claimedAt"
      """,
      nativeQuery = true)
  List<DispatchClaimRow> claim(
      @Param("uploadId") UUID uploadId, @Param("limit") int limit, @Param("token") UUID token);

  /**
   * Confirma la señal de {@code uploadId} solo con {@code token} vigente; devuelve las filas
   * actualizadas.
   */
  @Modifying
  @Query(
      value =
          """
      UPDATE message_attachment_cleanup_dispatch
      SET last_confirmed_at = statement_timestamp(),
          next_dispatch_at = GREATEST(eligible_at, next_attempt_at, statement_timestamp()) + interval '5 minutes',
          dispatch_token = NULL, dispatch_lease_until = NULL
      WHERE upload_id = :uploadId AND dispatch_token = :token
        AND dispatch_lease_until > statement_timestamp()
      """,
      nativeQuery = true)
  int confirm(@Param("uploadId") UUID uploadId, @Param("token") UUID token);

  /**
   * Reclama la ejecución elegible de {@code uploadId} con {@code token}; vacío si no se adquirió la
   * reserva.
   */
  @Query(
      value =
          """
      UPDATE message_attachment_cleanup_dispatch d
      SET execution_token = :token, execution_lease_until = statement_timestamp() + interval '5 minutes',
          dispatch_token = NULL, dispatch_lease_until = NULL,
          next_dispatch_at = statement_timestamp() + interval '5 minutes'
      WHERE d.upload_id = :uploadId AND GREATEST(d.eligible_at, d.next_attempt_at) <= statement_timestamp()
        AND (d.execution_lease_until IS NULL OR d.execution_lease_until <= statement_timestamp())
        AND (d.closure_state = 'AWAITING_CLOSURE' OR (d.closure_state = 'CLOSED' AND EXISTS
          (SELECT 1 FROM message_attachment_cleanup_generation g WHERE g.upload_id = d.upload_id AND g.state = 'PENDING')))
      RETURNING d.eligible_at AS "eligibleAt", d.execution_failures AS "executionFailures", d.execution_token AS "executionToken",
        (SELECT g.generation FROM message_attachment_cleanup_generation g
          WHERE g.upload_id = d.upload_id AND g.state = 'PENDING' ORDER BY g.generation, g.bucket LIMIT 1) AS generation,
        (SELECT g.bucket FROM message_attachment_cleanup_generation g
          WHERE g.upload_id = d.upload_id AND g.state = 'PENDING' ORDER BY g.generation, g.bucket LIMIT 1) AS bucket
      """,
      nativeQuery = true)
  Optional<ExecutionClaimRow> claimExecution(
      @Param("uploadId") UUID uploadId, @Param("token") UUID token);

  /**
   * Lee el próximo instante ejecutable de {@code uploadId} y el reloj de la consulta; vacío si el
   * trabajo es terminal o falta.
   */
  @Query(
      value =
          """
      SELECT GREATEST(d.eligible_at, d.next_attempt_at, d.execution_lease_until) AS "readyAt",
             statement_timestamp() AS "databaseTime"
      FROM message_attachment_cleanup_dispatch d
      WHERE d.upload_id = :uploadId
        AND (d.closure_state = 'AWAITING_CLOSURE' OR (d.closure_state = 'CLOSED' AND EXISTS
          (SELECT 1 FROM message_attachment_cleanup_generation g WHERE g.upload_id = d.upload_id AND g.state = 'PENDING')))
      """,
      nativeQuery = true)
  Optional<ExecutionTimingRow> executionTiming(@Param("uploadId") UUID uploadId);

  /**
   * Registra la decisión {@code state} de {@code uploadId} y programa demora si {@code pending};
   * devuelve las filas actualizadas.
   */
  @Modifying
  @Query(
      value =
          """
      UPDATE message_attachment_cleanup_dispatch
      SET closure_state = :state, execution_failures = 0,
          next_dispatch_at = CASE WHEN :pending THEN statement_timestamp() ELSE NULL END,
          next_attempt_at = CASE WHEN :pending THEN statement_timestamp() + interval '5 minutes' ELSE NULL END,
          execution_token = NULL, execution_lease_until = NULL,
          dispatch_token = NULL, dispatch_lease_until = NULL
      WHERE upload_id = :uploadId AND (closure_state = 'AWAITING_CLOSURE' OR
                                      (closure_state = 'FAILED' AND NOT :pending))
        AND eligible_at <= statement_timestamp()
      """,
      nativeQuery = true)
  int acceptClosure(
      @Param("uploadId") UUID uploadId,
      @Param("state") String state,
      @Param("pending") boolean pending);

  /**
   * Bloquea el trabajo CLOSED de {@code uploadId} hasta el fin de la transacción; vacío si no
   * existe.
   */
  @Query(
      value =
          """
      SELECT upload_id FROM message_attachment_cleanup_dispatch
      WHERE upload_id = :uploadId AND closure_state = 'CLOSED' FOR UPDATE
      """,
      nativeQuery = true)
  Optional<UUID> lockClosed(@Param("uploadId") UUID uploadId);

  /** Despierta el trabajo {@code uploadId} cuando sigue libre y con presupuesto intacto. */
  @Modifying
  @Query(
      value =
          """
      UPDATE message_attachment_cleanup_dispatch
        SET next_dispatch_at = statement_timestamp(), dispatch_token = NULL, dispatch_lease_until = NULL
        WHERE upload_id = :uploadId AND execution_token IS NULL AND execution_failures = 0
      """,
      nativeQuery = true)
  void wakeGeneration(@Param("uploadId") UUID uploadId);

  /**
   * Bloquea la ejecución vigente de {@code uploadId} con {@code token}; vacío si la reserva no es
   * válida.
   */
  @Query(
      value =
          """
      SELECT upload_id FROM message_attachment_cleanup_dispatch
      WHERE upload_id = :uploadId AND execution_token = :token
        AND execution_lease_until > statement_timestamp() FOR UPDATE
      """,
      nativeQuery = true)
  Optional<UUID> lockOwned(@Param("uploadId") UUID uploadId, @Param("token") UUID token);

  /**
   * Con lock vigente de {@code uploadId}, libera la reserva, guarda {@code failures}, y programa
   * {@code delay} si {@code pending}; {@code failed} cierra la obligación.
   */
  @Modifying
  @Query(
      value =
          """
      UPDATE message_attachment_cleanup_dispatch
      SET execution_token = NULL, execution_lease_until = NULL,
          execution_failures = :failures,
          closure_state = CASE WHEN :failed THEN 'FAILED' ELSE closure_state END,
          next_attempt_at = CASE WHEN :pending THEN statement_timestamp() + make_interval(secs => :delay) ELSE NULL END,
          next_dispatch_at = CASE WHEN :pending THEN statement_timestamp() ELSE NULL END
      WHERE upload_id = :uploadId
      """,
      nativeQuery = true)
  void finish(
      @Param("uploadId") UUID uploadId,
      @Param("pending") boolean pending,
      @Param("failures") int failures,
      @Param("delay") int delay,
      @Param("failed") boolean failed);

  /**
   * Abre limpieza de la reserva bloqueada {@code uploadId}; devuelve una fila si abrió o reabrió.
   */
  @Modifying
  @Query(
      value =
          """
      INSERT INTO message_attachment_cleanup_dispatch (upload_id, eligible_at, closure_state, next_dispatch_at)
      VALUES (:uploadId, statement_timestamp(), 'CLOSED', NULL)
      ON CONFLICT (upload_id) DO UPDATE SET closure_state = 'CLOSED', eligible_at = statement_timestamp(),
        execution_token = NULL, execution_lease_until = NULL, execution_failures = 0,
        dispatch_token = NULL, dispatch_lease_until = NULL, next_dispatch_at = NULL, next_attempt_at = NULL
      WHERE message_attachment_cleanup_dispatch.closure_state <> 'CLOSED'
      """,
      nativeQuery = true)
  int openCleanup(@Param("uploadId") UUID uploadId);

  /** Señal reservada por la sentencia de reclamo. */
  interface DispatchClaimRow {
    /**
     * @return identidad de la carga
     */
    UUID getUploadId();

    /**
     * @return token asignado en el reclamo
     */
    UUID getDispatchToken();

    /**
     * @return instante mínimo de entrega
     */
    Instant getEligibleAt();

    /**
     * @return reloj de base de la sentencia
     */
    Instant getClaimedAt();
  }

  /** Trabajo reservado y próxima generación pendiente, si existe. */
  interface ExecutionClaimRow {
    /**
     * @return fecha de elegibilidad de la obligación
     */
    Instant getEligibleAt();

    /**
     * @return fallos persistidos
     */
    int getExecutionFailures();

    /**
     * @return token asignado en el reclamo
     */
    UUID getExecutionToken();

    /**
     * @return generación pendiente, o null si corresponde solicitar cierre
     */
    Long getGeneration();

    /**
     * @return bucket de la generación, o null si corresponde solicitar cierre
     */
    String getBucket();
  }

  /** Reloj y elegibilidad que pertenecen a la misma sentencia. */
  interface ExecutionTimingRow {
    /**
     * @return primera fecha elegible observada
     */
    Instant getReadyAt();

    /**
     * @return reloj de base al observar la elegibilidad
     */
    Instant getDatabaseTime();
  }
}
