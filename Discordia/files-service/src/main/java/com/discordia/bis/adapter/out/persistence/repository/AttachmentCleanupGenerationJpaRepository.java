package com.discordia.bis.adapter.out.persistence.repository;

import com.discordia.bis.adapter.out.persistence.entity.AttachmentCleanupGenerationEntity;
import com.discordia.bis.adapter.out.persistence.entity.AttachmentCleanupGenerationId;
import java.util.UUID;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

/** Generaciones registradas de una obligación de limpieza. */
public interface AttachmentCleanupGenerationJpaRepository
    extends JpaRepository<AttachmentCleanupGenerationEntity, AttachmentCleanupGenerationId> {
  /**
   * Registra una generación de {@code uploadId} por {@code bucket} y {@code generation} con la
   * obligación bloqueada. Devuelve cero para un duplicado.
   */
  @Modifying
  @Query(
      value =
          """
      INSERT INTO message_attachment_cleanup_generation (upload_id, bucket, generation) VALUES (:uploadId, :bucket, :generation)
      ON CONFLICT (upload_id, bucket, generation) DO NOTHING
      """,
      nativeQuery = true)
  int insertIfAbsent(
      @Param("uploadId") UUID uploadId,
      @Param("bucket") String bucket,
      @Param("generation") long generation);

  /**
   * @param uploadId identidad de la obligación
   * @param state estado consultado
   * @return si existe al menos una generación con ese estado
   */
  boolean existsByIdUploadIdAndState(UUID uploadId, String state);
}
