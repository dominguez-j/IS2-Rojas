package com.discordia.voice.application.usecase;

import com.discordia.voice.application.port.out.PrivateCallStorePort;
import com.discordia.voice.domain.model.PrivateCall;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Almacén en memoria con la misma semántica de índices y compare-and-set que RedisPrivateCallStore,
 * sin TTL.
 */
class FakePrivateCallStore implements PrivateCallStorePort {

  private final Map<UUID, PrivateCall> calls = new HashMap<>();
  private final Map<String, UUID> active = new HashMap<>();

  @Override
  public boolean create(PrivateCall call) {
    if (calls.containsKey(call.callId())
        || active.containsKey(call.caller())
        || active.containsKey(call.callee())) {
      return false;
    }
    overwrite(call);
    return true;
  }

  /** Simula que otra instancia cambio la llamada entre la lectura y la escritura. */
  void overwrite(PrivateCall call) {
    calls.put(call.callId(), call);
    if (!call.status().isTerminal()) {
      active.put(call.caller(), call.callId());
      active.put(call.callee(), call.callId());
    }
  }

  @Override
  public Optional<PrivateCall> find(UUID callId) {
    return Optional.ofNullable(calls.get(callId));
  }

  @Override
  public Optional<UUID> activeCallOf(String username) {
    return Optional.ofNullable(active.get(username));
  }

  @Override
  public boolean transition(PrivateCall current, PrivateCall next) {
    if (!current.equals(calls.get(next.callId()))) {
      return false;
    }
    calls.put(next.callId(), next);
    if (next.status().isTerminal()) {
      active.remove(next.caller(), next.callId());
      active.remove(next.callee(), next.callId());
    } else {
      active.put(next.caller(), next.callId());
      active.put(next.callee(), next.callId());
    }
    return true;
  }
}
