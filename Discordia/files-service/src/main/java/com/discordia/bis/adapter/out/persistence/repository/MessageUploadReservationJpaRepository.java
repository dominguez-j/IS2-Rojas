package com.discordia.bis.adapter.out.persistence.repository;

import com.discordia.bis.adapter.out.persistence.entity.MessageUploadReservationEntity;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** PostgreSQL storage for reservations with concurrent idempotent inserts. */
public interface MessageUploadReservationJpaRepository
    extends JpaRepository<MessageUploadReservationEntity, UUID> {
  /**
   * Inserts a new reservation in the caller's transaction, preserving existing actor/key pairs.
   *
   * @param uploadId proposed upload identity
   * @param actorId canonical username
   * @param idempotencyKey key for preparation retries
   * @param serverId server UUID for a channel, or null for DM
   * @param scopeId channel or conversation UUID
   * @param filename display name
   * @param objectKey reserved storage object name
   * @param expiresAt initial UTC deadline
   * @param cleanupEligibleAt cleanup eligibility, or null when admission is disabled
   * @throws org.springframework.dao.DataAccessException on SQL or connection failure
   */
  @Modifying
  @Query(
      value =
          """
      WITH inserted AS (
          INSERT INTO message_upload_reservation
              (upload_id, actor_id, idempotency_key, server_id, scope_id, filename, object_key, expires_at)
          VALUES (:uploadId, :actorId, :idempotencyKey, :serverId, :scopeId, :filename, :objectKey, :expiresAt)
          ON CONFLICT (actor_id, idempotency_key) DO NOTHING
          RETURNING upload_id
      )
      INSERT INTO message_attachment_cleanup_dispatch (upload_id, eligible_at)
      SELECT upload_id, CAST(:cleanupEligibleAt AS timestamptz)
      FROM inserted WHERE CAST(:cleanupEligibleAt AS timestamptz) IS NOT NULL
      """,
      nativeQuery = true)
  void insertIfAbsent(
      @Param("uploadId") UUID uploadId,
      @Param("actorId") String actorId,
      @Param("idempotencyKey") UUID idempotencyKey,
      @Param("serverId") UUID serverId,
      @Param("scopeId") UUID scopeId,
      @Param("filename") String filename,
      @Param("objectKey") String objectKey,
      @Param("expiresAt") Instant expiresAt,
      @Param("cleanupEligibleAt") Instant cleanupEligibleAt);

  /**
   * Reads the reservation in the current transaction after the insertion attempt.
   *
   * @param actorId canonical username
   * @param idempotencyKey key for preparation retries
   * @return the stored reservation, or empty if the pair is absent
   * @throws org.springframework.dao.DataAccessException on SQL or connection failure
   */
  Optional<MessageUploadReservationEntity> findByActorIdAndIdempotencyKey(
      String actorId, UUID idempotencyKey);

  /**
   * Locks the reservation for an exact object name in the caller's write transaction.
   *
   * @param objectKey unique object key
   * @return managed row with a write lock, or empty when no reservation matches
   * @throws org.springframework.dao.DataAccessException on SQL, lock or connection failure
   */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select r from MessageUploadReservationEntity r where r.objectKey = :objectKey")
  Optional<MessageUploadReservationEntity> lockByObjectKey(@Param("objectKey") String objectKey);

  /**
   * @param uploadId identity to lock until the current transaction completes
   * @return matching managed row or empty if absent
   */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select r from MessageUploadReservationEntity r where r.uploadId = :uploadId")
  Optional<MessageUploadReservationEntity> lockByUploadId(@Param("uploadId") UUID uploadId);
}
