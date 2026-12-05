package com.discordia.server.domain.model;

import com.discordia.server.domain.exception.icon.ServerIconImageFormatInvalidException;
import com.discordia.server.domain.exception.icon.ServerIconImageTooLargeException;
import java.util.Set;

/**
 * Archivo que el cliente declara antes de subir el ícono: tipo y tamaño. Son las mismas reglas que
 * la foto de perfil; la URL firmada las exige y el servicio de imágenes vuelve a comprobar los
 * bytes, así que acá solo se rechaza temprano lo que de todos modos no pasaría.
 */
public record ServerIconUploadRequest(String contentType, long sizeBytes) {

  public static final long MAX_SIZE_BYTES = 5_000_000L;

  public static final Set<String> CONTENT_TYPES = Set.of("image/png", "image/jpeg", "image/webp");

  public ServerIconUploadRequest {
    if (contentType == null || !CONTENT_TYPES.contains(contentType)) {
      throw new ServerIconImageFormatInvalidException(
          "The server icon must be a PNG, JPEG or WebP file");
    }
    if (sizeBytes <= 0) {
      throw new ServerIconImageFormatInvalidException("The server icon image is empty");
    }
    if (sizeBytes > MAX_SIZE_BYTES) {
      throw new ServerIconImageTooLargeException(
          "The server icon must not exceed " + MAX_SIZE_BYTES + " bytes");
    }
  }
}
