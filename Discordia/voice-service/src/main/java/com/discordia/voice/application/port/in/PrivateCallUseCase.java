package com.discordia.voice.application.port.in;

import com.discordia.voice.domain.model.CallAccess;
import com.discordia.voice.domain.model.PrivateCall;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PrivateCallUseCase {

  /**
   * Inicia una llamada en la conversación directa. Si el usuario ya está en esa llamada, la
   * devuelve (re-entrada idempotente).
   */
  CallAccess start(UUID conversationId, boolean video, String username, String accessToken);

  /** Llamada abierta (sonando o activa) del usuario, si la tiene. */
  Optional<PrivateCall> current(String username);

  /** Llamadas entrantes que todavía suenan para el usuario. */
  List<PrivateCall> incoming(String username);

  PrivateCall get(UUID callId, String username);

  CallAccess accept(UUID callId, String username);

  PrivateCall reject(UUID callId, String username);

  PrivateCall end(UUID callId, String username);
}
