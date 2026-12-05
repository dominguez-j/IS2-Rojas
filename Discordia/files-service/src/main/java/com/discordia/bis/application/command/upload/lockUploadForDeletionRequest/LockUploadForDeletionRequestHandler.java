package com.discordia.bis.application.command.upload.lockUploadForDeletionRequest;

import com.discordia.bis.application.model.valueObject.DeletionRequest;

/**
 * Crea el control si falta, bloquea la carga y registra su cancelación antes de admitir la baja.
 */
public interface LockUploadForDeletionRequestHandler {
  /**
   * @param deletionRequest solicitud válida; el lock dura hasta finalizar la transacción activa
   */
  void handle(DeletionRequest deletionRequest);
}
