package com.discordia.bis.adapter.out.persistence.repository;

import com.discordia.bis.adapter.out.persistence.entity.UploadControlEntity;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Proyección de aprobaciones y copias exactas, sin mutaciones ni consultas a otros servicios. */
public interface ThumbnailRecoveryJpaRepository extends Repository<UploadControlEntity, UUID> {
  /**
   * @param after cursor exclusivo, null para inicio
   * @param only upload concreto, null para un lote
   * @param limit máximo positivo de filas
   * @return UUID, origen exacto y destino exacto del recibo aprobado; no toma locks
   */
  @Query(
      value =
          """
      SELECT u.upload_id, u.source_bucket, u.source_object, u.source_generation,
             i.result->>'validated_bucket', i.result->>'validated_object',
             CAST(i.result->>'validated_generation' AS bigint)
      FROM upload_control u
      JOIN inbox i ON i.operation_key = 'validation:' || u.source_bucket || ':' ||
          u.source_object || ':' || u.source_generation
      WHERE u.deletion_requested_at IS NULL AND i.state = 'COMPLETED'
        AND i.result->>'outcome' = 'APPROVED'
        AND i.result->>'upload_id' = CAST(u.upload_id AS text)
        AND i.result->>'source_bucket' = u.source_bucket
        AND i.result->>'source_object' = u.source_object
        AND i.result->>'source_generation' = CAST(u.source_generation AS text)
        AND i.result->>'validated_object' IN
          ('avatars/' || u.upload_id, 'server-icons/' || u.upload_id)
        AND EXISTS (SELECT 1 FROM promotion p WHERE p.upload_id=u.upload_id
          AND p.state='COPIED' AND p.destination_bucket=i.result->>'validated_bucket'
          AND p.destination_object=i.result->>'validated_object'
          AND p.destination_generation=CAST(i.result->>'validated_generation' AS bigint))
        AND NOT EXISTS (SELECT 1 FROM thumbnail_generation t WHERE t.upload_id=u.upload_id)
        AND NOT EXISTS (SELECT 1 FROM worker_task t WHERE t.task_key='thumbnail:' || u.upload_id)
        AND (CAST(:after AS uuid) IS NULL OR u.upload_id > CAST(:after AS uuid))
        AND (CAST(:only AS uuid) IS NULL OR u.upload_id = CAST(:only AS uuid))
      ORDER BY u.upload_id LIMIT :limit
      """,
      nativeQuery = true)
  List<Object[]> findCandidates(
      @Param("after") UUID after, @Param("only") UUID only, @Param("limit") int limit);
}
