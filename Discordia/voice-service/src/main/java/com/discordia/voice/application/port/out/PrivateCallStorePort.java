package com.discordia.voice.application.port.out;

import com.discordia.voice.domain.model.PrivateCall;
import java.util.Optional;
import java.util.UUID;

/** Estado de las llamadas privadas, compartido entre instancias del servicio. */
public interface PrivateCallStorePort {

  /** Crea la llamada e indexa a sus participantes solo si ambos siguen disponibles. */
  boolean create(PrivateCall call);

  Optional<PrivateCall> find(UUID callId);

  /** Llamada abierta del usuario, si la tiene. */
  Optional<UUID> activeCallOf(String username);

  /**
   * Cambia la llamada de {@code current} a {@code next} solo si lo guardado sigue siendo {@code
   * current} (compare-and-set atómico). Si {@code next} está abierta, renueva los índices de los
   * participantes; si terminó, queda consultable un rato y libera cada índice que todavía apunte a
   * esta llamada.
   *
   * @return {@code false} si otra operación cambió la llamada antes: hay que volver a leerla.
   */
  boolean transition(PrivateCall current, PrivateCall next);
}
