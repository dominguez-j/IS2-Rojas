package com.discordia.bis.application.usecase.thumbnail.executeThumbnail;

import com.discordia.bis.application.model.valueObject.TaskClaim;

/**
 * Ejecuta I/O fuera de transacción y consolida cada transición mediante casos de uso cortos. @param
 * claim tarea GENERATE_THUMBNAIL reclamada
 */
public interface ExecuteThumbnailUseCase {
  /**
   * Ejecuta I/O fuera de transacción y consolida cada transición mediante casos de uso
   * cortos. @param claim tarea GENERATE_THUMBNAIL reclamada Requiere entradas válidas; falla con
   * RuntimeException ante invariantes o persistencia.
   */
  void handle(TaskClaim claim);
}
