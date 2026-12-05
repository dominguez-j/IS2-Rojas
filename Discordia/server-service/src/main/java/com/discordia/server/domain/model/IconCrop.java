package com.discordia.server.domain.model;

import com.discordia.server.domain.exception.icon.ServerIconCropInvalidException;

/**
 * Recorte circular con el que se muestra el ícono, igual que el de la foto de perfil: dimensiones
 * declaradas por el cliente y un círculo en escala fija de 10.000, sin decodificar el archivo. El
 * original no cambia; el cliente aplica el recorte al mostrarlo.
 *
 * <p>{@code centerX} y {@code centerY} son fracciones del ancho y el alto ({@code 5000} es la
 * mitad); {@code radius} es fracción de la mitad del lado menor. Un centro omitido se completa con
 * la mitad y un radio omitido con el mayor que entra. Se comprueba con enteros de 64 bits, sin
 * redondeos, que el círculo entre en la imagen.
 */
public record IconCrop(
    Integer width, Integer height, Integer centerX, Integer centerY, Integer radius) {

  public static final int SCALE = 10_000;
  public static final int MAX_DIMENSION = 100_000;

  public IconCrop {
    centerX = centerX == null ? SCALE / 2 : centerX;
    centerY = centerY == null ? SCALE / 2 : centerY;
    requireDimensionsAndCenters(width, height, centerX, centerY);
    radius = radius == null ? maximumRadius(width, height, centerX, centerY) : radius;
    if (radius < 1 || radius > SCALE) {
      throw new ServerIconCropInvalidException("Radius must be 1..10000");
    }
    long diameter = (long) radius * Math.min(width, height);
    requireContained(width, centerX, diameter);
    requireContained(height, centerY, diameter);
  }

  /** Mayor radio representable en la escala que cabe en los cuatro bordes. */
  static int maximumRadius(int width, int height, int x, int y) {
    long side = Math.min(width, height);
    long horizontal = Math.min(2L * width * x, 2L * width * (SCALE - x)) / side;
    long vertical = Math.min(2L * height * y, 2L * height * (SCALE - y)) / side;
    return (int) Math.min(SCALE, Math.min(horizontal, vertical));
  }

  private static void requireDimensionsAndCenters(
      Integer width, Integer height, Integer x, Integer y) {
    if (width == null || height == null) {
      throw new ServerIconCropInvalidException("Dimensions are required");
    }
    if (width < 1 || width > MAX_DIMENSION || height < 1 || height > MAX_DIMENSION) {
      throw new ServerIconCropInvalidException("Declared dimensions must be between 1 and 100000");
    }
    if (x < 0 || x > SCALE || y < 0 || y > SCALE) {
      throw new ServerIconCropInvalidException("Centers must be 0..10000");
    }
  }

  private static void requireContained(int side, int center, long diameter) {
    if (diameter > 2L * side * center || diameter > 2L * side * (SCALE - center)) {
      throw new ServerIconCropInvalidException("Crop circle must fit inside the declared image");
    }
  }
}
