package com.discordia.bis.application.command.deletion.enqueDeletionTask;

import com.discordia.bis.application.model.valueObject.DeletionRequest;

/** Registra una tarea de baja por solicitud, sin ejecutarla ni acceder a GCS. */
public interface EnqueueDeletionTaskHandler {
  /**
   * @param deletionRequest solicitud admitida; participa en la transacción del llamador
   */
  void handle(DeletionRequest deletionRequest);
}
