package com.discordia.server.domain.model;

import com.discordia.server.domain.exception.emoji.EmojiImageFormatInvalidException;
import com.discordia.server.domain.exception.emoji.EmojiImageTooLargeException;
import java.util.Set;

/**
 * Archivo que el cliente declara antes de subirlo: tipo y tamaño. La URL firmada exige ese tipo y
 * ese rango de tamaño, y el servicio de imágenes vuelve a comprobar los bytes reales, así que acá
 * solo se rechaza temprano lo que de todos modos no pasaría.
 */
public record EmojiUpload(String contentType, long sizeBytes) {

  public static final long MAX_SIZE_BYTES = 5L * 1024 * 1024;

  public static final Set<String> CONTENT_TYPES = Set.of("image/png", "image/webp", "image/gif");

  public EmojiUpload {
    if (contentType == null || !CONTENT_TYPES.contains(contentType)) {
      throw new EmojiImageFormatInvalidException("The emoji image must be a PNG, WebP or GIF file");
    }
    if (sizeBytes <= 0) {
      throw new EmojiImageFormatInvalidException("The emoji image is empty");
    }
    if (sizeBytes > MAX_SIZE_BYTES) {
      throw new EmojiImageTooLargeException(
          "The emoji image must not exceed " + MAX_SIZE_BYTES + " bytes");
    }
  }
}
