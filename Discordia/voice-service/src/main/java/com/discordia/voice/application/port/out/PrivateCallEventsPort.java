package com.discordia.voice.application.port.out;

import com.discordia.voice.domain.model.PrivateCall;
import java.time.Instant;

/**
 * Aviso de que una llamada privada cambió de estado. Es best-effort: si se pierde, los clientes
 * recuperan el estado consultando {@code /calls/current} al reconectar o al volver a la app.
 */
public interface PrivateCallEventsPort {

  void callUpdated(PrivateCall call);

  /** Avisa a NS al crear una llamada, después de guardarla. */
  default void callRinging(PrivateCall call, Instant expiresAt) {}
}
