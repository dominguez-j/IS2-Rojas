package com.discordia.bis.application.usecase.validation.finalizeValidation;

import com.discordia.bis.application.command.validation.completeValidation.CompleteValidation;
import com.discordia.bis.application.result.MutationResult;

/** Resultado y solicitud de log con wrapper transaccional corto, sin GCS ni ACK. */
public interface FinalizeValidationUseCase {
  /**
   * Consolida resultado/inbox/outbox y solicita log solo si creó resultado. Un rollback revierte
   * base y descarta log de éxito.
   *
   * @param input entrada validada de la operación, no nula
   * @return si creó resultado durable
   */
  MutationResult handle(CompleteValidation input);
}
