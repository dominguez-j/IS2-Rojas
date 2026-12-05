package com.discordia.bis.application.model.factory.inboxEntry;

import com.discordia.bis.application.model.valueObject.DeletionRequest;
import com.discordia.bis.application.model.valueObject.InboxEntry;
import java.time.Instant;

/** Construye recibos inbox de baja con identidad y huella estables. */
public interface InboxEntryFactory {
  /**
   * @param request solicitud válida con event_id estable
   * @param now reloj durable UTC a microsegundos
   * @return recibo ADMITTED sin efectos de persistencia ni ACK
   */
  InboxEntry admittedFromDeletionRequestAndInstant(DeletionRequest request, Instant now);
}
