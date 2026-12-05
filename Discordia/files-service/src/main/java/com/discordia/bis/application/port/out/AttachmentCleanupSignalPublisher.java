package com.discordia.bis.application.port.out;

import com.discordia.bis.application.model.MessageUploadReservation;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/** Sends the internal wake-up for cleanup and verifies broker confirmation. */
public interface AttachmentCleanupSignalPublisher {
  /**
   * Publishes outside a database transaction.
   *
   * @param uploadId stable identity of the cleanup intent
   * @param delay nonnegative delay until the signal is eligible
   * @throws RuntimeException if publication could not be confirmed
   */
  void publish(UUID uploadId, Duration delay);

  /**
   * @param reservation immutable identity of the upload whose scope must be closed
   * @param eligibleAt durable cutoff already reached
   * @throws RuntimeException when the broker does not confirm publication
   */
  void requestClosure(MessageUploadReservation reservation, Instant eligibleAt);

  /**
   * Publishes the recorded terminal decision outside the transaction.
   *
   * @param result durable linked-attachment deletion result
   */
  void publishLinkedDeletionResult(LinkedAttachmentDeletionRepository.Record result);
}
