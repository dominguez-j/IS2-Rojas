package com.discordia.voice.domain.model;

/** Estado de una llamada privada. RINGING y ACTIVE siguen abiertas; el resto ya terminó. */
public enum CallStatus {
  RINGING,
  ACTIVE,
  REJECTED,
  MISSED,
  ENDED;

  public boolean isTerminal() {
    return this == REJECTED || this == MISSED || this == ENDED;
  }
}
