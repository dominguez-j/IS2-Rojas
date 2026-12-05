package com.discordia.bis.adapter.out.persistence.repository;

import com.discordia.bis.adapter.out.persistence.entity.*;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

/** Acceso JPA a WorkerTaskEntity; las consultas de bloqueo se invocan en transacciones cortas. */
public interface WorkerTaskJpaRepository extends JpaRepository<WorkerTaskEntity, UUID> {

  /**
   * Lee la hora UTC de PostgreSQL para reservas/backoff.
   *
   * @return instante de la sentencia, con precisión de la base
   */
  @Query(value = "SELECT statement_timestamp()", nativeQuery = true)
  Instant databaseTime();

  /**
   * Inserta worker_task con fechas y fallos iniciales indicados, estado READY y sin reserva. ON
   * CONFLICT(task_key) DO NOTHING conserva una fila existente sin verificar aquí que
   * kind/payload/fecha coincidan; esa comprobación pertenece a JpaTaskRepository. La operación
   * requiere una transacción del llamador.
   *
   * <p>Modifying hace que Spring Data ejecute este INSERT como modificación y devuelva la cantidad
   * de filas afectadas, no un conjunto de resultados. No confirma la transacción ni adquiere por sí
   * mismo el reclamo de la tarea.
   *
   * @param id identidad de fila
   * @param key clave lógica única
   * @param kind nombre del tipo de tarea
   * @param payload objeto JSON
   * @param at fecha normalizada a microsegundos
   * @param failures fallos previos del ciclo, de cero a cuatro
   * @param next próxima fecha, normalizada y no anterior a at
   * @return uno si insertó, cero si ya existía
   */
  @Modifying
  @Query(
      value =
          """
      INSERT INTO worker_task(task_id,task_key,kind,payload,scheduled_at,next_attempt_at,technical_failures)
      VALUES (:id,:key,:kind,CAST(:payload AS jsonb),:at,:next,:failures)
      ON CONFLICT(task_key) DO NOTHING
      """,
      nativeQuery = true)
  int insertIfAbsent(
      @Param("id") UUID id,
      @Param("key") String key,
      @Param("kind") String kind,
      @Param("payload") String payload,
      @Param("at") Instant at,
      @Param("failures") int failures,
      @Param("next") Instant next);

  /**
   * Encuentra la tarea identificada por clave de negocio.
   *
   * @param key clave no vacía
   * @return tarea o vacío
   */
  Optional<WorkerTaskEntity> findByTaskKey(String key);

  /**
   * Reclama y actualiza el lote en una sola sentencia PostgreSQL; sin espera por filas bloqueadas.
   *
   * @param kinds tipos admitidos
   * @param id identidad específica, o nulo para el lote
   * @param cutoff límite de elegibilidad, o nulo para usar el reloj de la base
   * @param flow grupo requerido o nulo cuando no se filtra
   * @param capacity máximo positivo
   * @param owner dueño del lote
   * @param token token nuevo para este lote
   * @param lease duración positiva en milisegundos
   * @return valores de los reclamos devueltos por PostgreSQL, independientes del contexto JPA
   */
  @Query(
      value =
          """
      WITH due AS (
        SELECT task_id, created_at,
          CASE WHEN state = 'RUNNING' THEN lease_until ELSE next_attempt_at END AS eligible_at
        FROM worker_task WHERE kind IN (:kinds)
          AND (CAST(:id AS uuid) IS NULL OR task_id = :id)
          AND (CAST(:cutoff AS timestamptz) IS NULL OR created_at <= :cutoff)
          AND (CAST(:flow AS text) IS NULL OR EXISTS (
            SELECT 1 FROM broker_work_dispatch b
            WHERE b.task_id = worker_task.task_id AND b.flow = :flow))
          AND (
          (state='READY' AND next_attempt_at <= LEAST(:cutoff, statement_timestamp())) OR
          (state='RUNNING' AND lease_until <= LEAST(:cutoff, statement_timestamp())))
        ORDER BY next_attempt_at, task_id LIMIT :capacity FOR UPDATE SKIP LOCKED
      )
      UPDATE worker_task t SET state='RUNNING',lease_token=:token,lease_owner=:owner,
        lease_until=statement_timestamp()+:lease * INTERVAL '1 millisecond'
      FROM due WHERE t.task_id=due.task_id
      RETURNING t.task_id AS "taskId", t.kind, CAST(t.payload AS text) AS payload,
                t.lease_token AS "leaseToken", t.lease_until AS "leaseUntil",
                due.created_at AS "createdAt", due.eligible_at AS "eligibleAt",
                statement_timestamp() AS "observedAt"
      """,
      nativeQuery = true)
  List<ClaimedTaskRow> claimTasksWithKind(
      @Param("kinds") Set<String> kinds,
      @Param("id") UUID id,
      @Param("cutoff") Instant cutoff,
      @Param("flow") String flow,
      @Param("capacity") int capacity,
      @Param("owner") String owner,
      @Param("token") UUID token,
      @Param("lease") long lease);

  /**
   * Clasifica una tarea DELETE por su obligación persistida, visible en la transacción de admisión.
   *
   * @param id identidad de la tarea DELETE recién insertada
   * @return grupo de baja si tiene una obligación asociada
   */
  @Query(
      value =
          """
      SELECT flow FROM broker_work_dispatch
      WHERE task_id = :id AND flow IN ('AVATAR_DELETE', 'EMOJI_DELETE', 'SERVER_ICON_DELETE')
      """,
      nativeQuery = true)
  Optional<String> findDeletionDispatchFlow(@Param("id") UUID id);

  /**
   * Calcula la demora de una tarea pendiente usando el reloj de base.
   *
   * @param flow grupo de despacho
   * @param id tarea
   * @return milisegundos de espera redondeados hacia arriba, o vacío si es terminal o ajena
   */
  @Query(
      value =
          """
      SELECT CAST(GREATEST(0, CEIL(EXTRACT(EPOCH FROM
        (eligible_at - statement_timestamp())) * 1000)) AS bigint)
      FROM broker_work_dispatch
      WHERE flow = :flow AND task_id = :id AND state IN ('READY', 'RUNNING')
      """,
      nativeQuery = true)
  Optional<Long> brokerTaskDelay(@Param("flow") String flow, @Param("id") UUID id);

  /**
   * Lee una página estable de tareas pendientes al corte, incluidas señales confirmadas vencidas.
   *
   * @param flow grupo de despacho
   * @param cutoff inicio de la ventana
   * @param after último ID leído, o nulo para comenzar
   * @return hasta cien IDs en orden ascendente
   */
  @Query(
      value =
          """
      SELECT task_id AS "taskId", created_at AS "createdAt", eligible_at AS "eligibleAt",
             statement_timestamp() AS "observedAt" FROM broker_work_dispatch
      WHERE flow = :flow AND created_at <= :cutoff AND state IN ('READY', 'RUNNING')
        AND (eligible_at <= :cutoff OR (state = 'READY' AND dispatch_confirmed_at IS NULL))
        AND (CAST(:after AS uuid) IS NULL OR task_id > :after)
      ORDER BY task_id LIMIT 100
      """,
      nativeQuery = true)
  List<RecoveryTaskRow> brokerTaskRecoveryPage(
      @Param("flow") String flow, @Param("cutoff") Instant cutoff, @Param("after") UUID after);

  /**
   * Registra la aceptación de una señal por el broker.
   *
   * @param id identidad de la tarea existente cuya señal fue aceptada
   */
  @Modifying
  @Query(
      value =
          """
      UPDATE worker_task SET dispatch_confirmed_at = statement_timestamp()
      WHERE task_id = :id
      """,
      nativeQuery = true)
  void confirmBrokerTaskDispatch(@Param("id") UUID id);

  /** Proyección escalar de una fila recién reclamada, sin identidad de entidad JPA. */
  interface ClaimedTaskRow extends RecoveryTaskRow {

    /**
     * @return tipo de tarea persistido
     */
    String getKind();

    /**
     * @return payload JSON serializado
     */
    String getPayload();

    /**
     * @return token asignado por el reclamo
     */
    UUID getLeaseToken();

    /**
     * @return vencimiento de la reserva asignada por PostgreSQL
     */
    Instant getLeaseUntil();
  }

  /** Proyección de identidad y tiempos de una tarea observados por PostgreSQL. */
  interface RecoveryTaskRow {
    /**
     * @return identidad de la tarea
     */
    UUID getTaskId();

    /**
     * @return instante de registro
     */
    Instant getCreatedAt();

    /**
     * @return instante de elegibilidad anterior a cualquier reclamo de este barrido
     */
    Instant getEligibleAt();

    /**
     * @return reloj de PostgreSQL al ejecutar la consulta
     */
    Instant getObservedAt();
  }

  /**
   * Consulta un reclamo vigente sin modificarlo.
   *
   * @param id tarea
   * @param token token del reclamo
   * @param now hora de base
   * @return tarea vigente o vacío
   */
  @Query(
      "select t from WorkerTaskEntity t where t.taskId=:id and t.leaseToken=:token and t.state=WorkerTaskState.RUNNING and t.leaseUntil>:now")
  Optional<WorkerTaskEntity> getTaskByIdAndTokenIfOwned(
      @Param("id") UUID id, @Param("token") UUID token, @Param("now") Instant now);

  /**
   * Bloquea un reclamo vigente antes de mutarlo.
   *
   * @param id tarea
   * @param token token del reclamo
   * @param now hora de base
   * @return tarea bloqueada o vacío
   */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query(
      "select t from WorkerTaskEntity t where t.taskId=:id and t.leaseToken=:token and t.state=WorkerTaskState.RUNNING and t.leaseUntil>:now")
  Optional<WorkerTaskEntity> lockTaskByIdAndTokenAndTime(
      @Param("id") UUID id, @Param("token") UUID token, @Param("now") Instant now);
}
