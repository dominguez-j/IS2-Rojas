package com.discordia.bis.application.usecase.messageUpload.cleanup;

import java.util.UUID;

/** Despacha una señal de limpieza identificada después de la admisión durable. */
public interface DispatchAttachmentCleanupUseCase {
  /**
   * @param uploadId carga admitida cuya señal se intenta publicar
   */
  void handle(UUID uploadId);
}
