package com.discordia.bis.application.usecase.validation.completeValidation;

import com.discordia.bis.application.command.validation.completeValidation.CompleteValidation;
import com.discordia.bis.application.exception.MessageConflict;
import com.discordia.bis.application.result.MutationResult;

/**
 * Consolida el primer resultado terminal con inbox, outbox y tarea en una transacción, sin GCS ni
 * broker.
 */
public interface CompleteValidationUseCase {
  /**
   * @param input entrada válida no nula; las suboperaciones participan en la transacción del
   *     llamador
   * @return resultado de la operación; no confirma mensajes ni ejecuta GCS
   * @throws MessageConflict si la identidad o el estado contradicen el trabajo autorizado
   */
  MutationResult handle(CompleteValidation input);
}
