package com.discordia.bis.application.query.validation.findValidationProgress;

import com.discordia.bis.application.exception.MessageConflict;
import com.discordia.bis.application.result.ValidationResult;
import com.discordia.bis.application.usecase.validation.validateImage.ValidateImage;

/** Consulta identidad, estado terminal y backoff; no inserta un inbox para una entrega nueva. */
public interface FindValidationProgressHandler {
  /**
   * @param input entrada válida no nula; las suboperaciones participan en la transacción del
   *     llamador
   * @return resultado de la operación; no confirma mensajes ni ejecuta GCS
   * @throws MessageConflict si la identidad o el estado contradicen el trabajo autorizado
   */
  ValidationResult handle(ValidateImage input);
}
