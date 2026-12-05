package com.discordia.bis.application.command.outbox.recordPublicationFailure;

import com.discordia.bis.application.result.PublicationFailureResult;

/** Registro de fallo técnico de envío. */
public interface RecordPublicationFailureHandler {
  /**
   * Contabiliza fallo/backoff por token vigente. El quinto termina el ciclo de reintentos
   * inmediatos y deja la misma publicación pendiente para recuperación.
   *
   * @param command entrada validada de la operación, no nula
   * @return contabilización y agotamiento
   */
  PublicationFailureResult handle(RecordPublicationFailure command);
}
