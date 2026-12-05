package com.discordia.bis.application.command.outbox.confirmPublication;

import com.discordia.bis.application.result.MutationResult;

/** Consolidación de outbox SENT y tarea COMPLETED. */
public interface ConfirmPublicationHandler {
  /**
   * Exige envío confirmado sin retorno; actualiza por token vigente, sin volver a publicar.
   *
   * @param command entrada validada de la operación, no nula
   * @return si confirmó durablemente
   */
  MutationResult handle(ConfirmPublication command);
}
