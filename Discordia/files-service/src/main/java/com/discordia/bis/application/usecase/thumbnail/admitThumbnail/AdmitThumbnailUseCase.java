package com.discordia.bis.application.usecase.thumbnail.admitThumbnail;

import com.discordia.bis.application.command.validation.completeValidation.CompleteValidation;

/**
 * Admite una sola miniatura en el commit positivo exterior; sin I/O ni ejecución inmediata. @param
 * input aprobación con copia comprobada
 */
public interface AdmitThumbnailUseCase {
  /**
   * Admite una sola miniatura en el commit positivo exterior; sin I/O ni ejecución
   * inmediata. @param input aprobación con copia comprobada Requiere entradas válidas; falla con
   * RuntimeException ante invariantes o persistencia.
   */
  void handle(CompleteValidation input);
}
