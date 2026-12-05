package com.discordia.bis.application.usecase.validation.publishValidationResult;

import com.discordia.bis.application.command.validation.completeValidation.CompleteValidation;
import com.discordia.bis.application.exception.MessageConflict;
import com.discordia.bis.application.result.ValidationPublicationResult;

/**
 * Construye y registra evento outbox y tarea de publicación; participa en el commit del resultado.
 */
public interface PublishValidationResultUseCase {
  /**
   * @param input entrada válida no nula; las suboperaciones participan en la transacción del
   *     llamador
   * @return resultado de la operación; no confirma mensajes ni ejecuta GCS
   * @throws MessageConflict si la identidad o el estado contradicen el trabajo autorizado
   */
  ValidationPublicationResult handle(CompleteValidation input);
}
