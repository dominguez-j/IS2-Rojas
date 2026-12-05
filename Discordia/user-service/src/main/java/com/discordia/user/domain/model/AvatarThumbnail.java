package com.discordia.user.domain.model;

import com.discordia.user.domain.model.valueObject.*;
import com.discordia.user.domain.policy.avatar.AvatarThumbnailPolicy;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import java.util.UUID;

/** Miniatura terminal de una carga; INVALIDATED conserva auditoría y nunca se sirve. */
public record AvatarThumbnail(
    UUID uploadId,
    AvatarThumbnailStatus status,
    AvatarObject output,
    AvatarContentType contentType,
    Long sizeBytes,
    Integer width,
    Integer height,
    String failureReason,
    Instant completedAt,
    Instant invalidatedAt) {
  public AvatarThumbnail {
    Objects.requireNonNull(uploadId);
    completedAt = Objects.requireNonNull(completedAt).truncatedTo(ChronoUnit.MICROS);
    if (invalidatedAt != null) invalidatedAt = invalidatedAt.truncatedTo(ChronoUnit.MICROS);
    AvatarThumbnailPolicy.run(
        status,
        output != null,
        contentType != null,
        sizeBytes,
        width,
        height,
        failureReason,
        completedAt,
        invalidatedAt);
  }

  public static AvatarThumbnail available(
      UUID uploadId,
      AvatarObject output,
      AvatarContentType contentType,
      long sizeBytes,
      int width,
      int height,
      Instant completedAt) {
    return new AvatarThumbnail(
        uploadId,
        AvatarThumbnailStatus.AVAILABLE,
        output,
        contentType,
        sizeBytes,
        width,
        height,
        null,
        completedAt,
        null);
  }

  public static AvatarThumbnail failed(UUID uploadId, String failureReason, Instant completedAt) {
    return new AvatarThumbnail(
        uploadId,
        AvatarThumbnailStatus.FAILED,
        null,
        null,
        null,
        null,
        null,
        failureReason,
        completedAt,
        null);
  }

  /** Marca la miniatura como no servible sin borrar el resultado terminal. */
  public AvatarThumbnail invalidate(Instant at) {
    if (status == AvatarThumbnailStatus.INVALIDATED) return this;
    return new AvatarThumbnail(
        uploadId,
        AvatarThumbnailStatus.INVALIDATED,
        output,
        contentType,
        sizeBytes,
        width,
        height,
        failureReason,
        completedAt,
        at);
  }

  public boolean isServable() {
    return status == AvatarThumbnailStatus.AVAILABLE;
  }

  /**
   * Compara el resultado terminal sin considerar la invalidación, para distinguir un reenvío de una
   * confirmación contradictoria.
   */
  public boolean hasSameTerminalResult(AvatarThumbnail other) {
    if (other == null || !uploadId.equals(other.uploadId)) return false;
    if (output == null || other.output == null)
      return output == null
          && other.output == null
          && Objects.equals(failureReason, other.failureReason);
    return output.equals(other.output)
        && Objects.equals(contentType, other.contentType)
        && Objects.equals(sizeBytes, other.sizeBytes)
        && Objects.equals(width, other.width)
        && Objects.equals(height, other.height);
  }
}
