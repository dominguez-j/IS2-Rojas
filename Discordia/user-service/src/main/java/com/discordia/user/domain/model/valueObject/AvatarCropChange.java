package com.discordia.user.domain.model.valueObject;

import com.discordia.user.domain.exception.InvalidAvatarCropException;
import java.util.UUID;

/** Edición completa de un recorte para una imagen concreta; nunca cambia otra carga. */
public record AvatarCropChange(UUID uploadId, AvatarCrop crop) {
  public AvatarCropChange {
    if (uploadId == null || crop == null)
      throw new InvalidAvatarCropException("Upload ID and crop are required");
  }
}
