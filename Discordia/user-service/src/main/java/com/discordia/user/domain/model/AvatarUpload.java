package com.discordia.user.domain.model;

import static com.discordia.user.domain.contract.AvatarContractVault.*;

import com.discordia.user.domain.exception.InvalidAvatarCropException;
import com.discordia.user.domain.exception.InvalidAvatarValidationException;
import com.discordia.user.domain.model.valueObject.AvatarContentType;
import com.discordia.user.domain.model.valueObject.AvatarCrop;
import com.discordia.user.domain.model.valueObject.AvatarUploadStatus;
import com.discordia.user.domain.model.valueObject.AvatarValidation;
import com.discordia.user.domain.model.valueObject.Username;
import com.discordia.user.domain.policy.avatar.*;
import java.time.Instant;
import java.util.UUID;

public record AvatarUpload(
    UUID uploadId,
    Username owner,
    long requestSequence,
    AvatarContentType contentType,
    String pendingBucket,
    String pendingObject,
    Instant requestedAt,
    Instant urlExpiresAt,
    Instant confirmationDeadline,
    AvatarUploadStatus status,
    String statusReason,
    AvatarValidation validation,
    Instant cancelledAt,
    AvatarCrop crop) {
  public AvatarUpload(
      UUID uploadId,
      Username owner,
      long requestSequence,
      AvatarContentType contentType,
      String pendingBucket,
      String pendingObject,
      Instant requestedAt,
      Instant urlExpiresAt,
      Instant confirmationDeadline,
      AvatarUploadStatus status,
      String statusReason,
      AvatarValidation validation,
      Instant cancelledAt) {
    this(
        uploadId,
        owner,
        requestSequence,
        contentType,
        pendingBucket,
        pendingObject,
        requestedAt,
        urlExpiresAt,
        confirmationDeadline,
        status,
        statusReason,
        validation,
        cancelledAt,
        null);
  }

  public AvatarUpload {
    requestedAt =
        java.util.Objects.requireNonNull(requestedAt)
            .truncatedTo(java.time.temporal.ChronoUnit.MICROS);
    urlExpiresAt =
        java.util.Objects.requireNonNull(urlExpiresAt)
            .truncatedTo(java.time.temporal.ChronoUnit.MICROS);
    confirmationDeadline =
        java.util.Objects.requireNonNull(confirmationDeadline)
            .truncatedTo(java.time.temporal.ChronoUnit.MICROS);
    if (cancelledAt != null) {
      cancelledAt = cancelledAt.truncatedTo(java.time.temporal.ChronoUnit.MICROS);
      if (status != AvatarUploadStatus.EXPIRED || statusReason == null || statusReason.isBlank())
        throw new IllegalArgumentException("Cancelled uploads must remain expired with a reason");
    }
    AvatarRequiredParametersPolicy.run(
        uploadId, owner, contentType, requestedAt, urlExpiresAt, confirmationDeadline, status);
    AvatarRequestSequencePolicy.run(requestSequence);
    AvatarPendingLocationPolicy.run(pendingBucket, pendingObject, uploadId);
    AvatarUploadDatesPolicy.run(requestedAt, urlExpiresAt, confirmationDeadline);
    AvatarInitialStatusPolicy.run(status, validation == null ? null : validation.approved());
  }

  /** Constructor conservado para crear intentos nuevos y reconstruir fixtures sin cancelación. */
  public AvatarUpload(
      UUID uploadId,
      Username owner,
      long requestSequence,
      AvatarContentType contentType,
      String pendingBucket,
      String pendingObject,
      Instant requestedAt,
      Instant urlExpiresAt,
      Instant confirmationDeadline,
      AvatarUploadStatus status,
      String statusReason,
      AvatarValidation validation) {
    this(
        uploadId,
        owner,
        requestSequence,
        contentType,
        pendingBucket,
        pendingObject,
        requestedAt,
        urlExpiresAt,
        confirmationDeadline,
        status,
        statusReason,
        validation,
        null);
  }

  /** Cancela definitivamente una carga sin resultado al alcanzar el plazo, no renueva su URL. */
  public AvatarUpload expireIfUnconfirmed(Instant now) {
    return validation == null && cancelledAt == null && !confirmationDeadline.isAfter(now)
        ? cancel(NO_CONFIRMATION, now)
        : this;
  }

  public AvatarUpload supersede() {
    if (status != AvatarUploadStatus.VALID)
      throw new IllegalStateException("Only a current avatar can be superseded");
    return withState(AvatarUploadStatus.EXPIRED, SUPERSEDED, validation);
  }

  public AvatarUpload remove() {
    if (status == AvatarUploadStatus.REJECTED)
      throw new IllegalStateException("Rejected attempts keep their rejection");
    return cancel(REMOVED, requestedAt);
  }

  /**
   * Marca cancelación irreversible; conservarla impide restaurar el avatar con un resultado tardío.
   */
  public AvatarUpload cancel(String reason, Instant now) {
    if (cancelledAt != null) return this;
    return new AvatarUpload(
        uploadId,
        owner,
        requestSequence,
        contentType,
        pendingBucket,
        pendingObject,
        requestedAt,
        urlExpiresAt,
        confirmationDeadline,
        AvatarUploadStatus.EXPIRED,
        reason,
        validation,
        now.truncatedTo(java.time.temporal.ChronoUnit.MICROS),
        crop);
  }

  /**
   * Incorpora el resultado enviado por BIS al intento que autorizó la carga a GCS. Comprueba que la
   * referencia de origen coincide con pendingBucket/pendingObject y que una aprobación apunta a
   * avatars/&lt;upload_id&gt;. El bucket de destino lo garantiza FS; US no lo compara con una
   * variable local. Si el intento ya tiene el mismo resultado, devuelve esta instancia sin
   * modificarla.
   *
   * @param imageValidationResult aprobación o rechazo de BIS, con origen y generación; una
   *     aprobación también incluye destino, generación, MIME y tamaño
   * @param approvedUploadCanBecomeCurrentAvatar decisión calculada por el servicio de selección;
   *     true permite marcar una aprobación VALID, false la marca EXPIRED/SUPERSEDED; un rechazo
   *     queda REJECTED salvo que el intento ya esté cancelado definitivamente: entonces se conserva
   *     EXPIRED y el motivo de cancelación, con el resultado nuevo para auditoría
   * @return copia con resultado y estado aplicados, o esta instancia si el resultado ya estaba
   *     registrado
   * @throws InvalidAvatarValidationException si las referencias no corresponden a este intento o el
   *     resultado contradice uno ya registrado
   */
  public AvatarUpload applyImageValidationResult(
      AvatarValidation imageValidationResult, boolean approvedUploadCanBecomeCurrentAvatar) {
    if (!pendingBucket.equals(imageValidationResult.source().bucket())
        || !pendingObject.equals(imageValidationResult.source().name())) {
      throw new InvalidAvatarValidationException(
          "Validation source does not match the registered upload");
    }
    if (imageValidationResult.approved()
        && !(APPROVED_PREFIX + uploadId).equals(imageValidationResult.target().name())) {
      throw new InvalidAvatarValidationException(
          "Validated object does not match the registered upload");
    }
    if (validation != null) {
      if (!validation.sameResult(imageValidationResult))
        throw new InvalidAvatarValidationException("Conflicting avatar validation result");
      return this;
    }
    if (cancelledAt != null)
      return withState(AvatarUploadStatus.EXPIRED, statusReason, imageValidationResult);
    if (!imageValidationResult.approved())
      return withState(
          AvatarUploadStatus.REJECTED, imageValidationResult.reason(), imageValidationResult);
    // Una cancelación definitiva conserva su estado, aunque el resultado recibido sea aprobado.
    return approvedUploadCanBecomeCurrentAvatar
        ? withState(AvatarUploadStatus.VALID, null, imageValidationResult)
        : withState(AvatarUploadStatus.EXPIRED, SUPERSEDED, imageValidationResult);
  }

  /**
   * Indica si el procesamiento del resultado de BIS o DELETE de avatar puede registrar una baja
   * física por upload_id: exige estado REJECTED o EXPIRED, incluso sin resultado ni generaciones.
   * No crea la obligación, no publica mensajes ni elimina archivos.
   *
   * @return true si el intento fue descartado y permite solicitar limpieza de su familia
   */
  public boolean isDiscardedAndRequiresPhysicalDeletion() {
    return status == AvatarUploadStatus.REJECTED || status == AvatarUploadStatus.EXPIRED;
  }

  private AvatarUpload withState(AvatarUploadStatus next, String reason, AvatarValidation result) {
    return new AvatarUpload(
        uploadId,
        owner,
        requestSequence,
        contentType,
        pendingBucket,
        pendingObject,
        requestedAt,
        urlExpiresAt,
        confirmationDeadline,
        next,
        reason,
        result,
        cancelledAt,
        crop);
  }

  /** Conserva identidad y estado; el recorte pertenece solo a esta carga. */
  public AvatarUpload withCrop(AvatarCrop nextCrop) {
    if (nextCrop == null) throw new InvalidAvatarCropException("Crop is required");
    return new AvatarUpload(
        uploadId,
        owner,
        requestSequence,
        contentType,
        pendingBucket,
        pendingObject,
        requestedAt,
        urlExpiresAt,
        confirmationDeadline,
        status,
        statusReason,
        validation,
        cancelledAt,
        nextCrop);
  }
}
