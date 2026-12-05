package com.discordia.bis.adapter.out.persistence.repository;

import com.discordia.bis.adapter.out.persistence.entity.AvatarUploadReservationEntity;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Almacenamiento PostgreSQL de reservas de avatar con inserción idempotente. */
public interface AvatarUploadReservationJpaRepository
    extends JpaRepository<AvatarUploadReservationEntity, UUID> {
  /**
   * Inserta una reserva nueva sin modificar un par propietario/clave existente.
   *
   * @param uploadId identidad propuesta
   * @param owner username canónico recibido de User Service
   * @param idempotencyKey clave de la preparación
   * @param contentType MIME declarado
   * @param objectKey clave pendiente
   * @param expiresAt vencimiento UTC
   * @param createdAt alta UTC
   */
  @Modifying
  @Query(
      value =
          """
      INSERT INTO avatar_upload_reservation
          (upload_id, owner, idempotency_key, content_type, object_key, expires_at, created_at)
      VALUES (:uploadId, :owner, :idempotencyKey, :contentType, :objectKey, :expiresAt, :createdAt)
      ON CONFLICT (owner, idempotency_key) DO NOTHING
      """,
      nativeQuery = true)
  void insertIfAbsent(
      @Param("uploadId") UUID uploadId,
      @Param("owner") String owner,
      @Param("idempotencyKey") UUID idempotencyKey,
      @Param("contentType") String contentType,
      @Param("objectKey") String objectKey,
      @Param("expiresAt") Instant expiresAt,
      @Param("createdAt") Instant createdAt);

  /**
   * @param owner username canónico
   * @param idempotencyKey clave de la preparación
   * @return reserva del par, o vacío
   */
  Optional<AvatarUploadReservationEntity> findByOwnerAndIdempotencyKey(
      String owner, UUID idempotencyKey);
}
