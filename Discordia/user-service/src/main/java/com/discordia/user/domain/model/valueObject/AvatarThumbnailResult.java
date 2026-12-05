package com.discordia.user.domain.model.valueObject;

import com.discordia.user.domain.policy.avatar.AvatarThumbnailResultPolicy;
import java.util.UUID;

/** Resultado terminal normalizado de una generación de miniatura. */
public record AvatarThumbnailResult(
    UUID uploadId,
    AvatarObject output,
    AvatarContentType contentType,
    Long sizeBytes,
    Integer width,
    Integer height,
    String failureReason) {
  public AvatarThumbnailResult {
    AvatarThumbnailResultPolicy.run(
        uploadId, output, contentType, sizeBytes, width, height, failureReason);
  }

  public static AvatarThumbnailResult available(
      UUID uploadId,
      AvatarObject output,
      AvatarContentType contentType,
      long sizeBytes,
      int width,
      int height) {
    return new AvatarThumbnailResult(uploadId, output, contentType, sizeBytes, width, height, null);
  }

  public static AvatarThumbnailResult failed(UUID uploadId, String failureReason) {
    return new AvatarThumbnailResult(uploadId, null, null, null, null, null, failureReason);
  }

  public boolean available() {
    return output != null;
  }
}
