package com.discordia.bis.application.command.validation.cancelValidationReceipt;

import com.discordia.bis.application.exception.MessageConflict;
import com.discordia.bis.application.result.CommandCompletedResult;
import com.discordia.bis.application.usecase.validation.validateImage.ValidateImage;

/** Cancela un recibo nuevo o FAILED, conservando resultados completados; requiere transacción. */
public interface CancelValidationReceiptHandler {
  /**
   * @param input entrada válida no nula; las suboperaciones participan en la transacción del
   *     llamador
   * @return resultado de la operación; no confirma mensajes ni ejecuta GCS
   * @throws MessageConflict si la identidad o el estado contradicen el trabajo autorizado
   */
  CommandCompletedResult handle(ValidateImage input);
}
