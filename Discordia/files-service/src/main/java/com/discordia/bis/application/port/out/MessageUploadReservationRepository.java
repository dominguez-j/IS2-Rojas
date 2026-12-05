package com.discordia.bis.application.port.out;

import com.discordia.bis.application.model.MessageUploadReservation;
import com.discordia.bis.application.model.valueObject.MessageUploadFinalization;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** Persists message upload attempts with durable uniqueness by actor and idempotency key. */
public interface MessageUploadReservationRepository {
  /**
   * Inserts the candidate if the actor/key pair is absent, without changing an existing row.
   *
   * @param candidate validated reservation, within an active write transaction
   * @param cleanupEligibleAt deadline for a durable cleanup intent admitted with a new reservation,
   *     or empty when cleanup admission is disabled
   * @throws com.discordia.bis.application.exception.PersistenceFailure on a technical write failure
   */
  void insertIfAbsent(MessageUploadReservation candidate, Optional<Instant> cleanupEligibleAt);

  /**
   * Reads the reservation for the given actor/key pair in the caller's transaction.
   *
   * @param actorId canonical actor username
   * @param idempotencyKey key identifying one logical preparation for the actor
   * @return stored reservation, or empty if the pair has no reservation
   * @throws com.discordia.bis.application.exception.PersistenceFailure on a technical read failure
   */
  Optional<MessageUploadReservation> find(String actorId, UUID idempotencyKey);

  /**
   * Reads an attempt by upload identity within a transaction and enforces actor ownership.
   *
   * @param uploadId lookup identity
   * @param actorId canonical username of the authenticated sender
   * @return matching reservation, or empty when absent or owned by another actor
   * @throws com.discordia.bis.application.exception.PersistenceFailure on a technical read failure
   */
  Optional<MessageUploadReservation> findOwned(UUID uploadId, String actorId);

  /**
   * @param uploadId upload identity in the current transaction
   * @return stored reservation, or empty if it does not exist
   * @throws com.discordia.bis.application.exception.PersistenceFailure on technical read failure
   */
  Optional<MessageUploadReservation> findByUploadId(UUID uploadId);

  /**
   * @param uploadId reservation identity in the current write transaction
   * @return the locked reservation, or empty when it does not exist
   */
  Optional<MessageUploadReservation> lockByUploadId(UUID uploadId);

  /**
   * @param uploadId locked reservation authorized for closure by Messaging
   */
  void close(UUID uploadId);

  /**
   * Reads and locks the unique reservation for the exact GCS object key until transaction end.
   *
   * @param objectKey exact object name from the configured attachment bucket
   * @return locked reservation, or empty for an unreserved object
   * @throws com.discordia.bis.application.exception.PersistenceFailure on a technical failure
   */
  Optional<MessageUploadReservation> lockByObjectKey(String objectKey);

  /**
   * Persists object metadata after the caller locked the reservation and accepted its first
   * finalization in the same transaction.
   *
   * @param uploadId locked reservation identity
   * @param finalization accepted metadata for its object key
   * @throws com.discordia.bis.application.exception.PersistenceFailure on a technical failure
   */
  void saveFinalization(UUID uploadId, MessageUploadFinalization finalization);
}
