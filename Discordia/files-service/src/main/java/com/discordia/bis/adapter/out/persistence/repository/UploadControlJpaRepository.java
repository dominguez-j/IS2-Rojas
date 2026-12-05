package com.discordia.bis.adapter.out.persistence.repository;

import com.discordia.bis.adapter.out.persistence.entity.*;
import jakarta.persistence.LockModeType;
import java.util.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

/**
 * Acceso JPA a UploadControlEntity; las consultas de bloqueo se invocan en transacciones cortas.
 */
public interface UploadControlJpaRepository extends JpaRepository<UploadControlEntity, UUID> {

  /**
   * Inserta control si falta; tolera ambas restricciones únicas concurrentes sin abortar la
   * transacción.
   *
   * @param id UUID no reutilizable del upload
   * @param bucket bucket de origen, o null para cancelación sin origen conocido
   * @param object clave de origen, o null junto con los otros campos
   * @param generation generación positiva o null junto con los otros campos
   * @param cancelled indica si el registro nuevo debe nacer cancelado
   * @return uno si creó control, cero si ya existe
   */
  @Modifying
  @Query(
      value =
          """
      INSERT INTO upload_control(upload_id, source_bucket, source_object, source_generation, deletion_requested_at)
      VALUES (:id, :bucket, :object, :generation,
        CASE WHEN :cancelled THEN statement_timestamp() ELSE NULL END)
      ON CONFLICT DO NOTHING
      """,
      nativeQuery = true)
  int insertIfAbsent(
      @Param("id") UUID id,
      @Param("bucket") String bucket,
      @Param("object") String object,
      @Param("generation") Long generation,
      @Param("cancelled") boolean cancelled);

  /**
   * Bloquea el control compartido por aprobación/baja.
   *
   * @param id UUID de upload
   * @return entidad bloqueada, o vacío si no existe
   */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select u from UploadControlEntity u where u.uploadId = :id")
  Optional<UploadControlEntity> lock(@Param("id") UUID id);
}
