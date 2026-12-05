package com.discordia.bis.application.model;

import com.discordia.bis.application.exception.AvatarReservationConflict;
import com.discordia.bis.application.exception.ExpiredAvatarReservation;
import com.discordia.bis.application.exception.InvalidAvatarUrlRequest;
import com.discordia.bis.domain.model.valueObject.ImageFormat;
import com.discordia.bis.domain.model.valueObject.UploadKind;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import java.util.UUID;

/** Identidad, dueño, contenido y vencimiento de una reserva de carga de avatar. */
public record AvatarUploadReservation(
    UUID uploadId,
    String owner,
    UUID idempotencyKey,
    String contentType,
    String objectKey,
    Instant expiresAt,
    Instant createdAt) {
  /** Vigencia máxima de la reserva y de la URL PUT. */
  public static final Duration TTL = Duration.ofMinutes(5);

  public AvatarUploadReservation {
    Objects.requireNonNull(uploadId);
    Objects.requireNonNull(idempotencyKey);
    if (owner == null
        || owner.isBlank()
        || owner.length() > 128
        || contentType == null
        || !UploadKind.AVATAR.accepts(ImageFormat.fromContentType(contentType).orElse(null))
        || !UploadKind.AVATAR.pendingObject(uploadId).equals(objectKey)
        || expiresAt == null
        || createdAt == null) {
      throw new InvalidAvatarUrlRequest();
    }
    expiresAt = expiresAt.truncatedTo(ChronoUnit.MICROS);
    createdAt = createdAt.truncatedTo(ChronoUnit.MICROS);
  }

  /**
   * Comprueba que un reintento con la misma clave conserva el propietario y el contenido.
   *
   * @param requestedOwner propietario recibido en el reintento
   * @param requestedContentType MIME recibido en el reintento
   * @param now instante de la comprobación, en UTC
   * @throws AvatarReservationConflict si la clave ya pertenece a otro contenido
   * @throws ExpiredAvatarReservation si la reserva ya venció
   */
  public void verifyReplay(String requestedOwner, String requestedContentType, Instant now) {
    if (!owner.equals(requestedOwner) || !contentType.equals(requestedContentType)) {
      throw new AvatarReservationConflict();
    }
    if (!now.isBefore(expiresAt)) throw new ExpiredAvatarReservation();
  }
}
