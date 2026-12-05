package com.discordia.bis.application.command.validation.completeValidationReceipt;

import com.discordia.bis.application.exception.MessageConflict;
import com.discordia.bis.application.result.CommandCompletedResult;

/**
 * Completa el inbox con el JSON del resultado, sin confirmar al broker; requiere transacción
 * activa.
 */
public interface CompleteValidationReceiptHandler {
  /**
   * @param input entrada válida no nula; las suboperaciones participan en la transacción del
   *     llamador
   * @return resultado de la operación; no confirma mensajes ni ejecuta GCS
   * @throws MessageConflict si la identidad o el estado contradicen el trabajo autorizado
   */
  CommandCompletedResult handle(CompleteValidationReceipt input);
}
