package com.discordia.voice.domain.model;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/**
 * Llamada 1:1 dentro de una conversación directa. Quien llama (caller) entra a la sala al iniciar;
 * quien recibe (callee) ve el aviso y decide si contesta.
 */
public record PrivateCall(
    UUID callId,
    UUID conversationId,
    String caller,
    String callee,
    CallStatus status,
    boolean video,
    Instant createdAt) {

  public boolean involves(String username) {
    return caller.equals(username) || callee.equals(username);
  }

  /** Username del otro participante. */
  public String peerOf(String username) {
    return caller.equals(username) ? callee : caller;
  }

  public PrivateCall withStatus(CallStatus newStatus) {
    return new PrivateCall(callId, conversationId, caller, callee, newStatus, video, createdAt);
  }

  /** Una llamada que sigue sonando después del tiempo de timbre se da por perdida. */
  public boolean ringingExpired(Instant now, Duration ringTimeout) {
    return status == CallStatus.RINGING && !createdAt.plus(ringTimeout).isAfter(now);
  }
}
