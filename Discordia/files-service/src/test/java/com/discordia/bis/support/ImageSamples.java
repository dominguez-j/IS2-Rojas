package com.discordia.bis.support;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Base64;
import javax.imageio.ImageIO;

public final class ImageSamples {
  private ImageSamples() {}

  public static byte[] image(String format) {
    try {
      var output = new ByteArrayOutputStream();
      ImageIO.write(new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB), format, output);
      return output.toByteArray();
    } catch (IOException failure) {
      throw new IllegalStateException(failure);
    }
  }

  public static byte[] webp() {
    return Base64.getDecoder().decode("UklGRiIAAABXRUJQVlA4IBYAAAAwAQCdASoBAAEADsD+JaQAA3AAAAAA");
  }
}
