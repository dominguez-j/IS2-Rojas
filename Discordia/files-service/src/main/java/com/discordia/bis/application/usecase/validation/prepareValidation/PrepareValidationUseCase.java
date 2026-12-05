package com.discordia.bis.application.usecase.validation.prepareValidation;

import com.discordia.bis.application.command.validation.prepareValidation.PrepareValidation;
import com.discordia.bis.application.exception.MessageConflict;
import com.discordia.bis.application.result.ValidationResult;

/**
 * Autoriza el inicio de inspección en una transacción corta; exige y renueva un reclamo vigente sin
 * mantener locks durante el procesamiento.
 */
public interface PrepareValidationUseCase {
  /**
   * @param input entrada válida no nula; las suboperaciones participan en la transacción del
   *     llamador
   * @return resultado de la operación; no confirma mensajes ni ejecuta GCS
   * @throws MessageConflict si la identidad o el estado contradicen el trabajo autorizado
   */
  ValidationResult handle(PrepareValidation input);
}
