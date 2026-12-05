package com.discordia.bis.application.command.deletion.replayDeletion;

import com.discordia.bis.application.model.valueObject.DeletionRequest;

/** Reactiva la confirmación de una baja completada, conservando su event_id y contenido. */
public interface ReplayDeletionHandler {
  /**
   * @param deletionRequest solicitud admitida de una obligación COMPLETED; requiere transacción
   * @throws com.discordia.bis.application.exception.MessageConflict si falta el resultado previo
   */
  void handle(DeletionRequest deletionRequest);
}
