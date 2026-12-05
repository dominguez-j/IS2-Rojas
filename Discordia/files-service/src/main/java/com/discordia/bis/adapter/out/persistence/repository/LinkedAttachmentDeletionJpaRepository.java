package com.discordia.bis.adapter.out.persistence.repository;

import com.discordia.bis.adapter.out.persistence.entity.LinkedAttachmentDeletionEntity;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

/** Admisión idempotente y cierre atómico de bajas de adjuntos vinculados. */
public interface LinkedAttachmentDeletionJpaRepository
    extends JpaRepository<LinkedAttachmentDeletionEntity, UUID> {
  /**
   * Registra {@code deletionId} con {@code uploadId}, {@code messageId}, {@code actorId}, {@code
   * scopeType}, {@code scopeId} y {@code result} inicial (nulo si autorizado). Devuelve cero para
   * un duplicado.
   */
  @Modifying
  @Query(
      value =
          """
      INSERT INTO linked_attachment_deletion (deletion_id, upload_id, message_id, actor_id, scope_type, scope_id, result)
      VALUES (:deletionId, :uploadId, :messageId, :actorId, :scopeType, :scopeId, :result) ON CONFLICT (deletion_id) DO NOTHING
      """,
      nativeQuery = true)
  int insertIfAbsent(
      @Param("deletionId") UUID deletionId,
      @Param("uploadId") UUID uploadId,
      @Param("messageId") UUID messageId,
      @Param("actorId") String actorId,
      @Param("scopeType") String scopeType,
      @Param("scopeId") UUID scopeId,
      @Param("result") String result);

  /**
   * Consolida solicitudes de {@code uploadId} tras resolver generaciones. Devuelve solo filas
   * cerradas por esta sentencia.
   */
  @Query(
      value =
          """
      UPDATE linked_attachment_deletion d
      SET result = CASE WHEN EXISTS (SELECT 1 FROM message_attachment_cleanup_generation g
        WHERE g.upload_id = d.upload_id AND g.state = 'FAILED') THEN 'FAILED' ELSE 'COMPLETED' END
      WHERE d.upload_id = :uploadId AND d.result IS NULL
        AND EXISTS (SELECT 1 FROM message_attachment_cleanup_dispatch w
          WHERE w.upload_id = d.upload_id AND w.closure_state = 'CLOSED')
        AND EXISTS (SELECT 1 FROM message_attachment_cleanup_generation g WHERE g.upload_id = d.upload_id)
        AND NOT EXISTS (SELECT 1 FROM message_attachment_cleanup_generation g
          WHERE g.upload_id = d.upload_id AND g.state = 'PENDING')
      RETURNING d.*
      """,
      nativeQuery = true)
  List<LinkedAttachmentDeletionEntity> complete(@Param("uploadId") UUID uploadId);
}
