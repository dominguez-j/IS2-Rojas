package com.discordia.bis.application.usecase.validation.resolveValidationState;

import com.discordia.bis.application.exception.MessageConflict;
import com.discordia.bis.application.result.ValidationResult;
import com.discordia.bis.application.usecase.validation.validateImage.ValidateImage;

/** Coordina control, identidad y cancelación dentro de la transacción del caso de uso exterior. */
public interface ResolveValidationStateUseCase {
  /**
   * @param input entrada válida no nula; las suboperaciones participan en la transacción del
   *     llamador
   * @return resultado de la operación; no confirma mensajes ni ejecuta GCS
   * @throws MessageConflict si la identidad o el estado contradicen el trabajo autorizado
   */
  ValidationResult handle(ValidateImage input);
}
