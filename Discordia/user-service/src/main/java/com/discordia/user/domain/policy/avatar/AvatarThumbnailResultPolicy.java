package com.discordia.user.domain.policy.avatar;

import static com.discordia.user.domain.contract.AvatarContractVault.*;

import com.discordia.user.domain.exception.InvalidAvatarThumbnailException;
import com.discordia.user.domain.model.valueObject.AvatarContentType;
import com.discordia.user.domain.model.valueObject.AvatarObject;
import java.util.Objects;
import java.util.UUID;

/** Valida el resultado terminal recibido antes de decidir si se persiste como servible. */
public final class AvatarThumbnailResultPolicy {
  private AvatarThumbnailResultPolicy() {}

  public static void run(
      UUID uploadId,
      AvatarObject output,
      AvatarContentType contentType,
      Long sizeBytes,
      Integer width,
      Integer height,
      String failureReason) {
    if (uploadId == null)
      throw new InvalidAvatarThumbnailException("Avatar thumbnail requires an upload");
    if (output == null) {
      if (contentType != null || sizeBytes != null || width != null || height != null)
        throw new InvalidAvatarThumbnailException("Failed thumbnail has unexpected output fields");
      if (!AvatarThumbnailPolicy.isKnownFailureReason(failureReason))
        throw new InvalidAvatarThumbnailException("Unknown thumbnail failure reason");
      return;
    }
    if (contentType == null || !WEBP.equals(contentType.value()))
      throw new InvalidAvatarThumbnailException("Thumbnail output must be image/webp");
    if (!Objects.equals(THUMBNAIL_PREFIX + uploadId + THUMBNAIL_SUFFIX, output.name()))
      throw new InvalidAvatarThumbnailException(
          "Thumbnail output does not belong to the registered upload");
    if (sizeBytes == null
        || sizeBytes < 1
        || sizeBytes > MAX_THUMBNAIL_BYTES
        || width == null
        || width < 1
        || width > MAX_THUMBNAIL_DIMENSION
        || height == null
        || height < 1
        || height > MAX_THUMBNAIL_DIMENSION
        || failureReason != null)
      throw new InvalidAvatarThumbnailException("Available thumbnail has invalid metadata");
  }
}
