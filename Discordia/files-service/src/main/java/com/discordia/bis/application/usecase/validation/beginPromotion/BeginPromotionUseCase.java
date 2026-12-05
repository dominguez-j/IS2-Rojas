package com.discordia.bis.application.usecase.validation.beginPromotion;

import com.discordia.bis.application.command.validation.beginPromotion.BeginPromotion;
import com.discordia.bis.application.exception.MessageConflict;
import com.discordia.bis.application.result.PromotionResult;

/** Comprueba el estado e inserta el intento de copia antes de GCS, en un único commit. */
public interface BeginPromotionUseCase {
  /**
   * @param input entrada válida no nula; las suboperaciones participan en la transacción del
   *     llamador
   * @return resultado de la operación; no confirma mensajes ni ejecuta GCS
   * @throws MessageConflict si la identidad o el estado contradicen el trabajo autorizado
   */
  PromotionResult handle(BeginPromotion input);
}
