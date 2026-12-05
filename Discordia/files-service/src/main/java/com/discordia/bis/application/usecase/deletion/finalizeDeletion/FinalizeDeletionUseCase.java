package com.discordia.bis.application.usecase.deletion.finalizeDeletion;

import com.discordia.bis.application.command.deletion.completeDeletion.CompleteDeletion;
import com.discordia.bis.application.result.MutationResult;

/** Cierre y solicitud de log con wrapper transaccional corto, sin GCS. */
public interface FinalizeDeletionUseCase {
  /**
   * Exige cierre GCS previamente comprobado. Consolida tarea/inbox/outbox y solicita log solo si
   * aplicó; el log se difiere hasta commit.
   *
   * @param command entrada validada de la operación, no nula
   * @return si aplicó el cierre
   */
  MutationResult handle(CompleteDeletion command);
}
