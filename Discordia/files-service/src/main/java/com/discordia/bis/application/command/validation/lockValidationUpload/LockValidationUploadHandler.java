package com.discordia.bis.application.command.validation.lockValidationUpload;

import com.discordia.bis.application.exception.MessageConflict;
import com.discordia.bis.application.result.UploadControlResult;
import com.discordia.bis.application.usecase.validation.validateImage.ValidateImage;

/** Crea si falta y bloquea el control de la generación recibida; requiere transacción activa. */
public interface LockValidationUploadHandler {
  /**
   * @param input entrada válida no nula; las suboperaciones participan en la transacción del
   *     llamador
   * @return resultado de la operación; no confirma mensajes ni ejecuta GCS
   * @throws MessageConflict si la identidad o el estado contradicen el trabajo autorizado
   */
  UploadControlResult handle(ValidateImage input);
}
