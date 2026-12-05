package com.discordia.bis.adapter.out.persistence.repository;

import com.discordia.bis.adapter.out.persistence.entity.ThumbnailGenerationEntity;
import java.util.UUID;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

/**
 * SQL limitado a persistencia del snapshot; no decide transiciones ni invoca otros repositorios.
 */
public interface ThumbnailGenerationJpaRepository
    extends JpaRepository<ThumbnailGenerationEntity, UUID> {
  /**
   * @param id upload no nulo @param payload JSON válido @return filas insertadas; requiere
   *     transacción
   */
  @Modifying
  @Query(
      value =
          "INSERT INTO thumbnail_generation(upload_id,payload) VALUES (:id,CAST(:payload AS jsonb)) ON CONFLICT(upload_id) DO NOTHING",
      nativeQuery = true)
  int insertIfAbsent(@Param("id") UUID id, @Param("payload") String payload);
}
