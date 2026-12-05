package com.discordia.bis.domain.model.valueObject;

import java.util.Arrays;
import java.util.Optional;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * Formatos de imagen admitidos por BIS y su MIME canónico. La inspección determina el formato real
 * por contenido; una extensión o un MIME declarado por el cliente no prueban su validez.
 */
@Getter
@RequiredArgsConstructor
public enum ImageFormat {
  /** Imagen PNG; su MIME canónico es image/png y se comprueban su firma, chunks y cabeceras. */
  PNG("image/png"),
  /** Imagen JPEG; su MIME canónico es image/jpeg y se comprueban sus marcadores y estructura. */
  JPEG("image/jpeg"),
  /**
   * Imagen WebP; su MIME canónico es image/webp y se comprueban su contenedor RIFF y estructura.
   */
  WEBP("image/webp"),
  /**
   * Imagen GIF (87a u 89a); su MIME canónico es image/gif y se recorren sus bloques hasta el
   * trailer. Puede ser animada.
   */
  GIF("image/gif");

  /** MIME canónico que se utiliza al representar este formato en un resultado aprobado. */
  private final String contentType;

  /**
   * Busca el formato cuyo MIME canónico coincide exactamente con el texto recibido. No inspecciona
   * bytes ni normaliza mayúsculas, espacios o parámetros MIME.
   *
   * @param contentType MIME a buscar; un valor nulo o no reconocido no tiene correspondencia
   * @return formato correspondiente, o vacío si no hay coincidencia exacta
   */
  public static Optional<ImageFormat> fromContentType(String contentType) {
    return Arrays.stream(values())
        .filter(format -> format.contentType.equals(contentType))
        .findFirst();
  }
}
