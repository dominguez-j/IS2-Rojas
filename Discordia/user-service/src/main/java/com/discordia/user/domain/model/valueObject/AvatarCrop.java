package com.discordia.user.domain.model.valueObject;

import com.discordia.user.domain.policy.avatar.AvatarCropPolicy;

/**
 * Dimensiones declaradas y círculo de presentación; escala fija 10.000, sin decodificar el archivo.
 */
public record AvatarCrop(
    Integer width, Integer height, Integer centerX, Integer centerY, Integer radius) {
  public AvatarCrop {
    centerX = centerX == null ? AvatarCropPolicy.SCALE / 2 : centerX;
    centerY = centerY == null ? AvatarCropPolicy.SCALE / 2 : centerY;
    radius =
        radius == null ? AvatarCropPolicy.maximumRadius(width, height, centerX, centerY) : radius;
    AvatarCropPolicy.run(width, height, centerX, centerY, radius);
  }
}
