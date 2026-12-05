package com.discordia.bis.application.usecase.messageUpload.cleanup;

import com.discordia.bis.application.model.valueObject.AttachmentClosureResult;
import java.util.UUID;

/** Aplica la decisión de Messaging a la obligación de limpieza. */
public interface AcceptAttachmentClosureUseCase {
  /**
   * @param uploadId carga cuya decisión se recibió
   * @param result decisión de cierre que se aplica si sigue vigente
   */
  void handle(UUID uploadId, AttachmentClosureResult result);
}
