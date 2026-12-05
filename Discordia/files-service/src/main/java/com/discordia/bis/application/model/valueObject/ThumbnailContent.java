package com.discordia.bis.application.model.valueObject;

import com.discordia.bis.application.exception.InvalidThumbnail;
import java.util.Arrays;

/** Bytes de salida acotados y cabeceras inspeccionadas; nunca se serializa en persistencia. */
public record ThumbnailContent(byte[] bytes, int width, int height) {
  public ThumbnailContent {
    if (bytes == null
        || bytes.length < 1
        || bytes.length > 300_000
        || width < 1
        || width > 256
        || height < 1
        || height > 256) throw new InvalidThumbnail();
    bytes = bytes.clone();
  }

  @Override
  public byte[] bytes() {
    return bytes.clone();
  }

  @Override
  public boolean equals(Object other) {
    return other instanceof ThumbnailContent content
        && width == content.width
        && height == content.height
        && Arrays.equals(bytes, content.bytes);
  }

  @Override
  public int hashCode() {
    return 31 * (31 * Arrays.hashCode(bytes) + width) + height;
  }

  @Override
  public String toString() {
    return "ThumbnailContent[redacted]";
  }
}
