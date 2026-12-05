package com.discordia.user.domain.model;

import static com.discordia.user.domain.contract.AvatarContractVault.DELETION_SAFETY_SECONDS;

import com.discordia.user.domain.exception.InvalidAvatarValidationException;
import com.discordia.user.domain.policy.avatar.AvatarDeletionParametersPolicy;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

public record AvatarDeletion(
    UUID deletionId,
    UUID uploadId,
    String reason,
    Instant notBefore,
    long requestNumber,
    UUID eventId,
    Instant retryAfter,
    Instant completedAt) {
  public AvatarDeletion {
    AvatarDeletionParametersPolicy.run(
        deletionId, uploadId, reason, notBefore, requestNumber, eventId, retryAfter);
  }

  /** Construye una baja sin conocer el resultado de validación ni las ubicaciones físicas. */
  public static AvatarDeletion requested(AvatarUpload upload, Instant now, Duration interval) {
    return requested(upload, now, interval, DELETION_SAFETY_SECONDS);
  }

  /** Aplica el margen de seguridad configurado por infraestructura sin depender de su vault. */
  public static AvatarDeletion requested(
      AvatarUpload upload, Instant now, Duration interval, long safetySeconds) {
    UUID deletionId =
        UUID.nameUUIDFromBytes(
            (com.discordia.user.domain.contract.AvatarContractVault.IDENTITY_PREFIX
                    + upload.uploadId())
                .getBytes(StandardCharsets.UTF_8));
    Instant notBefore = upload.urlExpiresAt().plusSeconds(safetySeconds);
    return new AvatarDeletion(
        deletionId,
        upload.uploadId(),
        upload.statusReason(),
        notBefore,
        1,
        eventId(deletionId, 1),
        later(now, notBefore).plus(interval),
        null);
  }

  public AvatarDeletion retry(Instant now, Instant publishedAt, Duration interval) {
    if (completedAt != null || publishedAt == null || now.isBefore(retryAfter)) return this;
    Instant deadline = later(publishedAt, notBefore).plus(interval);
    if (now.isBefore(deadline))
      return new AvatarDeletion(
          deletionId, uploadId, reason, notBefore, requestNumber, eventId, deadline, null);
    long next = Math.incrementExact(requestNumber);
    return new AvatarDeletion(
        deletionId,
        uploadId,
        reason,
        notBefore,
        next,
        eventId(deletionId, next),
        now.plus(interval),
        null);
  }

  public AvatarDeletion complete(
      UUID confirmedUpload, long confirmedRequest, Instant occurredAt, Instant receivedAt) {
    if (!uploadId.equals(confirmedUpload)
        || confirmedRequest < 1
        || confirmedRequest > requestNumber
        || occurredAt == null
        || occurredAt.isBefore(notBefore)
        || occurredAt.isAfter(receivedAt)) {
      throw new InvalidAvatarValidationException(
          "Deletion confirmation does not match its request");
    }
    if (completedAt != null) return this;
    return new AvatarDeletion(
        deletionId, uploadId, reason, notBefore, requestNumber, eventId, retryAfter, occurredAt);
  }

  private static UUID eventId(UUID deletionId, long number) {
    return UUID.nameUUIDFromBytes((deletionId + ":" + number).getBytes(StandardCharsets.UTF_8));
  }

  private static Instant later(Instant first, Instant second) {
    return first.isAfter(second) ? first : second;
  }
}
