package com.discordia.user.domain.policy.avatar;

import static com.discordia.user.domain.contract.AvatarContractVault.*;

import com.discordia.user.domain.exception.InvalidAvatarThumbnailException;
import com.discordia.user.domain.model.valueObject.AvatarThumbnailStatus;
import java.time.Instant;
import java.util.Set;

/** Comprueba la combinación terminal de columnas de una miniatura. */
public final class AvatarThumbnailPolicy {
  private static final Set<String> FAILURE_REASONS =
      Set.of(
          THUMBNAIL_OUTPUT_TOO_LARGE,
          THUMBNAIL_INVALID_OUTPUT,
          THUMBNAIL_INVALID_DIMENSIONS,
          THUMBNAIL_TECHNICAL_ATTEMPTS_EXHAUSTED);

  private AvatarThumbnailPolicy() {}

  public static void run(
      AvatarThumbnailStatus status,
      boolean outputPresent,
      boolean contentTypePresent,
      Long sizeBytes,
      Integer width,
      Integer height,
      String failureReason,
      Instant completedAt,
      Instant invalidatedAt) {
    if (status == null || completedAt == null)
      throw new InvalidAvatarThumbnailException("Avatar thumbnail requires a terminal result");
    if (invalidatedAt != null && status != AvatarThumbnailStatus.INVALIDATED)
      throw new InvalidAvatarThumbnailException("Only invalidated thumbnails carry a timestamp");
    switch (status) {
      case AVAILABLE -> {
        requireOutput(outputPresent, contentTypePresent, sizeBytes, width, height);
        if (failureReason != null || invalidatedAt != null)
          throw new InvalidAvatarThumbnailException("Available thumbnails have no failure");
      }
      case FAILED -> {
        requireFailure(outputPresent, contentTypePresent, sizeBytes, width, height, failureReason);
        if (invalidatedAt != null)
          throw new InvalidAvatarThumbnailException("Failed thumbnails are not invalidated");
      }
      case INVALIDATED -> {
        if (invalidatedAt == null)
          throw new InvalidAvatarThumbnailException("Invalidated thumbnails require a timestamp");
        if (outputPresent || contentTypePresent) {
          requireOutput(outputPresent, contentTypePresent, sizeBytes, width, height);
          if (failureReason != null)
            throw new InvalidAvatarThumbnailException("Invalidated output has no failure");
        } else {
          requireFailure(
              outputPresent, contentTypePresent, sizeBytes, width, height, failureReason);
        }
      }
    }
  }

  public static boolean isKnownFailureReason(String reason) {
    return reason != null && FAILURE_REASONS.contains(reason);
  }

  private static void requireOutput(
      boolean outputPresent,
      boolean contentTypePresent,
      Long sizeBytes,
      Integer width,
      Integer height) {
    if (!outputPresent
        || !contentTypePresent
        || sizeBytes == null
        || sizeBytes < 1
        || sizeBytes > MAX_THUMBNAIL_BYTES
        || width == null
        || width < 1
        || width > MAX_THUMBNAIL_DIMENSION
        || height == null
        || height < 1
        || height > MAX_THUMBNAIL_DIMENSION)
      throw new InvalidAvatarThumbnailException("Available thumbnail requires a valid output");
  }

  private static void requireFailure(
      boolean outputPresent,
      boolean contentTypePresent,
      Long sizeBytes,
      Integer width,
      Integer height,
      String failureReason) {
    if (outputPresent || contentTypePresent || sizeBytes != null || width != null || height != null)
      throw new InvalidAvatarThumbnailException("Failed thumbnails have no output");
    if (!isKnownFailureReason(failureReason))
      throw new InvalidAvatarThumbnailException("Unknown thumbnail failure reason");
  }
}
