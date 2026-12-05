package com.discordia.bis.application.command.validation.recordMalformedEvent;

import com.discordia.bis.application.port.out.InboxRepository;
import com.discordia.bis.application.result.CommandCompletedResult;

/** Registro de entrada malformada Pub/Sub. */
public interface RecordMalformedEventHandler {
  /**
   * Conserva ID y huella antes de permitir ACK, sin cuerpo ni rechazo de contenido.
   *
   * @param command entrada validada de la operación, no nula
   * @return operación sin excepción: inbox contiene el recibo invalid:pubsub con FAILED y cinco
   *     fallos, o se conservó la fila que ya existía para esa clave; no distingue duplicado
   * @see InboxRepository#recordMalformed
   */
  CommandCompletedResult handle(RecordMalformedEvent command);
}
