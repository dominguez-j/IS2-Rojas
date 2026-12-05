package com.discordia.bis.domain.policy.image;

import com.discordia.bis.domain.model.valueObject.ImageFormat;
import java.nio.ByteBuffer;

/**
 * Política pura por formato, sin decodificar todos los píxeles. No modifica contenido, posición o
 * límite del buffer.
 */
public interface ImageFormatPolicy {
  /**
   * Reconoce firma entre posición y límite; no garantiza estructura válida.
   *
   * @param bytes buffer no nulo; archivo entre posición y límite
   * @return true si reconoce la firma
   */
  boolean supports(ByteBuffer bytes);

  /**
   * Comprueba firma y estructura; un contenido inválido devuelve false. No garantiza decodificación
   * de todos los píxeles.
   *
   * @param bytes buffer no nulo; archivo entre posición y límite
   * @return true si pasa comprobaciones estructurales
   */
  boolean isValid(ByteBuffer bytes);

  /**
   * Identifica el formato de esta política, sin inspeccionar un archivo.
   *
   * @return value object PNG, JPEG, WEBP o GIF
   */
  ImageFormat format();
}
