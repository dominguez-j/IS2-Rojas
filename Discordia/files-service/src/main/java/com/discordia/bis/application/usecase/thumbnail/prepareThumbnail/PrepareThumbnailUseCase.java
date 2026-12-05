package com.discordia.bis.application.usecase.thumbnail.prepareThumbnail;

import com.discordia.bis.application.model.valueObject.*;
import java.util.Optional;

/**
 * Autoriza cada fase bajo el upload; TRANSFORM renueva una vez y WRITE registra intención. @param
 * claim reclamo recibido @param stage fase a autorizar @return trabajo activo o vacío por
 * pérdida/cancelación
 */
public interface PrepareThumbnailUseCase {
  /**
   * Autoriza cada fase bajo el upload; TRANSFORM renueva una vez y WRITE registra intención. @param
   * claim reclamo recibido @param stage fase a autorizar @return trabajo activo o vacío por
   * pérdida/cancelación Requiere entradas válidas; falla con RuntimeException ante invariantes o
   * persistencia.
   */
  Optional<ThumbnailJob> handle(TaskClaim claim, ThumbnailStage stage);
}
