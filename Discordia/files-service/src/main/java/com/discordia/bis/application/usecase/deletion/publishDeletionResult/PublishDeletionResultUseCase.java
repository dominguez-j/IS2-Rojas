package com.discordia.bis.application.usecase.deletion.publishDeletionResult;

import com.discordia.bis.application.model.valueObject.DeletionResult;

/**
 * Registra confirmación y tarea outbox dentro de la transacción de cierre; no publica al broker.
 */
public interface PublishDeletionResultUseCase {
  /**
   * @param result baja consolidada no nula con identidad y último request_no estables
   */
  void handle(DeletionResult result);
}
