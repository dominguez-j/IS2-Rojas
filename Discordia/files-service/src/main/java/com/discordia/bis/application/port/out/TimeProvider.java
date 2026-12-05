package com.discordia.bis.application.port.out;

import java.time.Instant;

/** Reloj de persistencia para coordinación entre instancias, independiente de su reloj local. */
public interface TimeProvider {
  /**
   * @return instante UTC del motor de persistencia, truncado a microsegundos
   */
  Instant now();
}
