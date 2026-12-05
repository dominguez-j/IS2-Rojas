package com.discordia.bis.adapter.out.persistence.repository;

import com.discordia.bis.adapter.out.persistence.entity.*;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

/**
 * Acceso JPA a DeletionRequestEntity; las consultas de bloqueo se invocan en transacciones cortas.
 */
public interface DeletionRequestJpaRepository extends JpaRepository<DeletionRequestEntity, UUID> {

  /**
   * Bloquea una obligación para admitir/consolidar solicitudes.
   *
   * @param id identidad de baja
   * @return obligación bloqueada, o vacío
   */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select d from DeletionRequestEntity d where d.deletionId = :id")
  Optional<DeletionRequestEntity> lockById(@Param("id") UUID id);

  /**
   * Selecciona obligaciones activas sin trabajo vigente, omitiendo locks ajenos en el barrido.
   *
   * @param uploadId carga conocida, o null para barrer obligaciones vencidas
   * @param cutoff fecha de corte, o null para usar el reloj de PostgreSQL
   * @param limit máximo positivo de obligaciones
   * @return obligaciones bloqueadas durante esta transacción
   */
  @Query(
      value =
          """
      SELECT d.* FROM deletion_request d
      WHERE d.state = 'ACTIVE'
        AND (CAST(:uploadId AS uuid) IS NULL OR d.upload_id = :uploadId)
        AND (CAST(:uploadId AS uuid) IS NOT NULL OR
             d.not_before <= LEAST(:cutoff, statement_timestamp()))
        AND NOT EXISTS (SELECT 1 FROM worker_task t WHERE t.kind IN ('DELETE','RECONCILE')
          AND CAST(t.payload->>'deletion_id' AS uuid) = d.deletion_id AND t.state IN ('READY','RUNNING'))
        AND NOT EXISTS (SELECT 1 FROM worker_task t
          WHERE t.task_key = 'reconcile:' || d.deletion_id || ':' || d.latest_request_no)
      ORDER BY d.not_before,d.deletion_id LIMIT :limit FOR UPDATE OF d SKIP LOCKED
      """,
      nativeQuery = true)
  List<DeletionRequestEntity> lockRecoverable(
      @Param("uploadId") UUID uploadId, @Param("cutoff") Instant cutoff, @Param("limit") int limit);
}
