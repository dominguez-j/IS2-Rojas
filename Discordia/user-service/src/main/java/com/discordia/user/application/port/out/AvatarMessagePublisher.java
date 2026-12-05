package com.discordia.user.application.port.out;

import com.discordia.user.application.model.AvatarPublication;

/** Publicación externa confirmada; nunca implica que BIS haya terminado una baja. */
public interface AvatarMessagePublisher {
  /**
   * Publica como mensaje persistente y espera confirmación sin retorno.
   *
   * @param publication mensaje con identidad estable y destino contractual
   * @throws RuntimeException ante fallo técnico, timeout, NACK o retorno sin destino
   */
  void publish(AvatarPublication publication);
}
