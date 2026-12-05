package com.discordia.bis.application.port.out;

import com.discordia.bis.application.model.valueObject.PendingEvent;

/**
 * Puerto de publicación confirmada; no actualiza outbox ni garantiza una sola entrega al
 * consumidor.
 */
public interface EventPublisher {
  /**
   * Envía al exchange/routing key persistidos. Retorna tras confirmación positiva sin retorno;
   * timeout, devolución o fallo lanzan excepción. Una excepción no demuestra que el broker no
   * recibió el mensaje.
   *
   * @param event evento persistido; si es Optional, contenedor no nulo
   */
  void publish(PendingEvent event);
}
