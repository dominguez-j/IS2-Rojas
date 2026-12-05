package com.discordia.bis.application.query.validation.findValidationReceipt;

import com.discordia.bis.application.exception.MessageConflict;
import com.discordia.bis.application.result.ValidationReceiptResult;
import com.discordia.bis.application.usecase.validation.validateImage.ValidateImage;

/** Obtiene un recibo existente o construye un candidato, sin escribir en la base. */
public interface FindValidationReceiptHandler {
  /**
   * @param input entrada válida no nula; las suboperaciones participan en la transacción del
   *     llamador
   * @return resultado de la operación; no confirma mensajes ni ejecuta GCS
   * @throws MessageConflict si la identidad o el estado contradicen el trabajo autorizado
   */
  ValidationReceiptResult handle(ValidateImage input);
}
