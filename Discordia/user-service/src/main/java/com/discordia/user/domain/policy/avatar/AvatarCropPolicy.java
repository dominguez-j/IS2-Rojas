package com.discordia.user.domain.policy.avatar;

import com.discordia.user.domain.exception.InvalidAvatarCropException;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

/** Comprueba rangos y contención mediante enteros de 64 bits, sin redondeo ni flotantes. */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class AvatarCropPolicy {
  public static final int SCALE = 10_000;
  public static final int MAX_DIMENSION = 100_000;

  public static void run(Integer width, Integer height, Integer x, Integer y, Integer radius) {
    requireDimensionsAndCenters(width, height, x, y);
    if (radius == null || radius < 1 || radius > SCALE)
      throw new InvalidAvatarCropException("Radius must be 1..10000");
    long diameter = (long) radius * Math.min(width, height);
    requireContained(width, x, diameter);
    requireContained(height, y, diameter);
  }

  /** Mayor radio representable en la escala acordada que cabe en los cuatro bordes. */
  public static int maximumRadius(Integer width, Integer height, Integer x, Integer y) {
    requireDimensionsAndCenters(width, height, x, y);
    long side = Math.min(width, height);
    long horizontal = Math.min(2L * width * x, 2L * width * (SCALE - x)) / side;
    long vertical = Math.min(2L * height * y, 2L * height * (SCALE - y)) / side;
    return (int) Math.min(SCALE, Math.min(horizontal, vertical));
  }

  private static void requireDimensionsAndCenters(
      Integer width, Integer height, Integer x, Integer y) {
    if (width == null || height == null || x == null || y == null)
      throw new InvalidAvatarCropException("Dimensions and centers are required");
    if (width < 1 || width > MAX_DIMENSION || height < 1 || height > MAX_DIMENSION)
      throw new InvalidAvatarCropException("Declared dimensions must be between 1 and 100000");
    if (x < 0 || x > SCALE || y < 0 || y > SCALE)
      throw new InvalidAvatarCropException("Centers must be 0..10000");
  }

  private static void requireContained(int side, int center, long diameter) {
    if (diameter > 2L * side * center || diameter > 2L * side * (SCALE - center))
      throw new InvalidAvatarCropException("Crop circle must fit inside the declared image");
  }
}
