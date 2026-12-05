package com.discordia.bis.adapter.out.persistence.repository;

import com.discordia.bis.adapter.out.persistence.entity.*;
import com.discordia.bis.application.model.valueObject.PromotionState;
import java.util.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

/** Acceso JPA a PromotionEntity; las consultas de bloqueo se invocan en transacciones cortas. */
public interface PromotionJpaRepository extends JpaRepository<PromotionEntity, UUID> {

  /**
   * Lee todas las filas promotion con el upload_id indicado, sin filtrar estado ni bloquearlas.
   * Cada autorización de copia genera otro promotion_id; duplicados concurrentes o reintentos
   * pueden registrar varias promociones aunque recuperen una única generación de destino GCS. La
   * consulta no crea promociones ni certifica que una copia se haya realizado.
   *
   * @param uploadId UUID del upload
   * @return todas las promociones registradas, incluidas UNCERTAIN/COPIED/CLEANED; lista vacía si
   *     no hay filas. No se garantiza orden
   */
  List<PromotionEntity> findByUploadId(UUID uploadId);

  /**
   * Comprueba que una aprobación tenga copia registrada.
   *
   * @param uploadId identidad del intento
   * @param bucket destino permitido
   * @param object clave de destino
   * @param generation versión copiada
   * @param state estado requerido, COPIED para aprobar
   * @return true si existe la copia coincidente
   */
  boolean existsByUploadIdAndDestinationBucketAndDestinationObjectAndDestinationGenerationAndState(
      UUID uploadId, String bucket, String object, Long generation, PromotionState state);

  /**
   * Consulta el upload de una promoción sin cargarla antes de bloquear su control.
   *
   * @param id identidad de promoción
   * @return upload_id de la fila promotion; vacío únicamente si ese promotion_id no existe
   */
  @Query("select p.uploadId from PromotionEntity p where p.promotionId = :id")
  Optional<UUID> uploadId(@Param("id") UUID id);
}
