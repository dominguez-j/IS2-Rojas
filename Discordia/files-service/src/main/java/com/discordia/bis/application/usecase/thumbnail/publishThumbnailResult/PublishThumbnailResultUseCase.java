package com.discordia.bis.application.usecase.thumbnail.publishThumbnailResult;

import com.discordia.bis.application.model.valueObject.ThumbnailJob;

/**
 * Registra resultado terminal y tarea outbox dentro de la transacción exterior; no publica. @param
 * job AVAILABLE o FAILED con identidad estable
 */
public interface PublishThumbnailResultUseCase {
  /**
   * Registra resultado terminal y tarea outbox dentro de la transacción exterior; no
   * publica. @param job AVAILABLE o FAILED con identidad estable Requiere entradas válidas; falla
   * con RuntimeException ante invariantes o persistencia.
   */
  void handle(ThumbnailJob job);
}
