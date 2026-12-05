package com.discordia.bis.application.port.out;

import com.discordia.bis.application.model.valueObject.ThumbnailContent;
import com.discordia.bis.application.model.valueObject.ThumbnailJob;

/**
 * Solicita la transformación externa fuera de transacciones, sin renovar ni reintentar por su
 * cuenta.
 */
public interface ThumbnailTransformer {
  /**
   * @param job trabajo autorizado, con fuente y receta fijas @return WebP estático acotado;
   *     ThumbnailRejected ante negativo concluyente y RuntimeException ante falla técnica
   */
  ThumbnailContent transform(ThumbnailJob job);
}
