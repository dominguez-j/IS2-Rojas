package com.discordia.bis.application.usecase.deletion.completeDeletion;

import com.discordia.bis.application.command.deletion.completeDeletion.CompleteDeletion;
import com.discordia.bis.application.result.MutationResult;

/** Consolidación durable de baja y confirmación. */
public interface CompleteDeletionUseCase {
  /**
   * Exige cierre GCS y marcadores válidos en toda la familia; consolida tarea, inbox y outbox por
   * token vigente.
   *
   * @param command entrada validada de la operación, no nula
   * @return si aplicó el cierre
   */
  MutationResult handle(CompleteDeletion command);
}
