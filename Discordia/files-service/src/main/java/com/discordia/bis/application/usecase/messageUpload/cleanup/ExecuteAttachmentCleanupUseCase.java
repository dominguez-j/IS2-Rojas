package com.discordia.bis.application.usecase.messageUpload.cleanup;

import java.util.UUID;

/** Coordina el trabajo elegible de cierre o borrado. */
public interface ExecuteAttachmentCleanupUseCase {
  /**
   * @param uploadId carga admitida cuya tarea se debe ejecutar o diferir
   */
  void handle(UUID uploadId);
}
