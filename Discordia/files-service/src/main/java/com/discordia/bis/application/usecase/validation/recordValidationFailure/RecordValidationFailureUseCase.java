package com.discordia.bis.application.usecase.validation.recordValidationFailure;

import com.discordia.bis.application.command.validation.recordValidationFailure.RecordValidationFailure;
import com.discordia.bis.application.exception.MessageConflict;
import com.discordia.bis.application.result.ValidationFailureResult;

/**
 * Consolida un fallo técnico con backoff y límite de cinco sin convertirlo en rechazo de contenido.
 */
public interface RecordValidationFailureUseCase {
  /**
   * @param input entrada válida no nula; las suboperaciones participan en la transacción del
   *     llamador
   * @return resultado de la operación; no confirma mensajes ni ejecuta GCS
   * @throws MessageConflict si la identidad o el estado contradicen el trabajo autorizado
   */
  ValidationFailureResult handle(RecordValidationFailure input);
}
