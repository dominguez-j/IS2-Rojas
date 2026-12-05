package com.discordia.bis.application.usecase.validation.recordPromotion;

import com.discordia.bis.application.command.validation.recordPromotion.RecordPromotion;
import com.discordia.bis.application.exception.MessageConflict;
import com.discordia.bis.application.result.CommandCompletedResult;

/**
 * Registra la versión copiada después de bloquear su carga; conserva CLEANED ante respuestas
 * tardías.
 */
public interface RecordPromotionUseCase {
  /**
   * @param input entrada válida no nula; las suboperaciones participan en la transacción del
   *     llamador
   * @return resultado de la operación; no confirma mensajes ni ejecuta GCS
   * @throws MessageConflict si la identidad o el estado contradicen el trabajo autorizado
   */
  CommandCompletedResult handle(RecordPromotion input);
}
