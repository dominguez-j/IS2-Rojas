package com.discordia.bis.application.model;

import com.discordia.bis.application.exception.ExpiredMessageUploadReservation;
import com.discordia.bis.application.exception.MessageConflict;
import com.discordia.bis.application.model.valueObject.MessageUploadDestination;
import com.discordia.bis.application.model.valueObject.MessageUploadFinalization;
import com.discordia.bis.application.result.MessageUploadConfirmationResult;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/** Durable identity, destination and deadline of a message upload attempt. */
public record MessageUploadReservation(
    UUID uploadId,
    String actorId,
    UUID idempotencyKey,
    MessageUploadDestination destination,
    String filename,
    String objectKey,
    Instant expiresAt,
    boolean closed,
    Optional<MessageUploadFinalization> finalization) {
  private static final Duration LINK_GRACE_PERIOD = Duration.ofHours(24);

  public MessageUploadReservation(
      UUID uploadId,
      String actorId,
      UUID idempotencyKey,
      MessageUploadDestination destination,
      String filename,
      String objectKey,
      Instant expiresAt) {
    this(
        uploadId,
        actorId,
        idempotencyKey,
        destination,
        filename,
        objectKey,
        expiresAt,
        false,
        Optional.empty());
  }

  public MessageUploadReservation {
    Objects.requireNonNull(uploadId);
    Objects.requireNonNull(idempotencyKey);
    Objects.requireNonNull(destination);
    Objects.requireNonNull(objectKey);
    Objects.requireNonNull(finalization);
    if (finalization.isPresent()
        && !objectKey.equals(finalization.orElseThrow().object().object())) {
      throw new IllegalArgumentException("Finalization must belong to the reserved object");
    }
    if (actorId == null || actorId.isBlank() || filename == null || filename.isBlank()) {
      throw new IllegalArgumentException("Actor and filename are required for a message upload");
    }
    expiresAt = expiresAt.truncatedTo(ChronoUnit.MICROS);
  }

  public void verifyReplay(
      MessageUploadDestination requestedDestination, String requestedFilename, Instant now) {
    if (!destination.equals(requestedDestination) || !filename.equals(requestedFilename)) {
      throw new MessageConflict();
    }
    if (closed || !now.truncatedTo(ChronoUnit.MICROS).isBefore(expiresAt)) {
      throw new ExpiredMessageUploadReservation();
    }
  }

  public Instant cleanupEligibleAt() {
    return expiresAt.plus(LINK_GRACE_PERIOD);
  }

  public MessageUploadConfirmationResult evaluateFinalization(MessageUploadFinalization event) {
    if (!objectKey.equals(event.object().object())) {
      return MessageUploadConfirmationResult.UNRESERVED;
    }
    if (closed) return MessageUploadConfirmationResult.CLOSED;
    return finalization
        .map(
            existing ->
                existing.equals(event)
                    ? MessageUploadConfirmationResult.DUPLICATE
                    : MessageUploadConfirmationResult.CONFLICT)
        .orElse(MessageUploadConfirmationResult.CONFIRMED);
  }
}
