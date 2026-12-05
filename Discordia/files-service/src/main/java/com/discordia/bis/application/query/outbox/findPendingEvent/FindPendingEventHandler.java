package com.discordia.bis.application.query.outbox.findPendingEvent;

import com.discordia.bis.application.result.PendingEventResult;

/** Query de evento outbox, sin escrituras. */
public interface FindPendingEventHandler {
  /**
   * Busca PENDING asociado al reclamo vigente.
   *
   * @param query entrada validada de consulta, no nula
   * @return evento opcional
   */
  PendingEventResult handle(FindPendingEvent query);
}
