package com.discordia.bis.application.model.factory.pendingEvent;

import com.discordia.bis.application.model.valueObject.OutboxEntry;
import com.discordia.bis.application.model.valueObject.PendingEvent;

/** Construye el mensaje publicable desde los datos durables del outbox, sin I/O. */
public interface PendingEventFactory {
  /**
   * @param outboxEntry evento no nulo cuya publicación autoriza el llamador
   * @return mensaje con la identidad, destino y payload persistidos, sin modificarlos
   */
  PendingEvent fromOutboxEntry(OutboxEntry outboxEntry);
}
