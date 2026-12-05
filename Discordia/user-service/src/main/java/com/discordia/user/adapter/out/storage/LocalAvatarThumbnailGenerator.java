package com.discordia.user.adapter.out.storage;

import com.discordia.user.domain.exception.InvalidAvatarValidationException;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import javax.imageio.ImageIO;

/** Genera una miniatura PNG local sin depender de ImageKit ni de GCS. */
public final class LocalAvatarThumbnailGenerator {
  private static final int MAX_DIMENSION = 256;

  public LocalThumbnail generate(byte[] bytes) {
    var source = read(bytes);
    int width = source.getWidth();
    int height = source.getHeight();
    double scale =
        Math.min(1.0, Math.min((double) MAX_DIMENSION / width, (double) MAX_DIMENSION / height));
    int targetWidth = Math.max(1, (int) Math.round(width * scale));
    int targetHeight = Math.max(1, (int) Math.round(height * scale));
    var output =
        new BufferedImage(
            targetWidth,
            targetHeight,
            source.getColorModel().hasAlpha()
                ? BufferedImage.TYPE_INT_ARGB
                : BufferedImage.TYPE_INT_RGB);
    Graphics2D graphics = output.createGraphics();
    try {
      graphics.setRenderingHint(
          RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
      graphics.drawImage(source, 0, 0, targetWidth, targetHeight, null);
    } finally {
      graphics.dispose();
    }
    try (var png = new ByteArrayOutputStream()) {
      ImageIO.write(output, "png", png);
      var pngBytes = png.toByteArray();
      if (pngBytes.length <= 300_000) {
        return new LocalThumbnail(pngBytes, "image/png", targetWidth, targetHeight);
      }
      try (var jpeg = new ByteArrayOutputStream()) {
        ImageIO.write(output, "jpg", jpeg);
        return new LocalThumbnail(jpeg.toByteArray(), "image/jpeg", targetWidth, targetHeight);
      }
    } catch (IOException failure) {
      throw new InvalidAvatarValidationException("Could not generate local thumbnail");
    }
  }

  private static BufferedImage read(byte[] bytes) {
    try {
      var image = ImageIO.read(new ByteArrayInputStream(bytes));
      if (image == null) throw new InvalidAvatarValidationException("Unsupported local image");
      return image;
    } catch (IOException failure) {
      throw new InvalidAvatarValidationException("Could not read local image");
    }
  }

  public record LocalThumbnail(byte[] bytes, String contentType, int width, int height) {}
}
