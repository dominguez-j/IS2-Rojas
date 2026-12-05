package com.discordia.voice.application.usecase;

import static com.discordia.voice.domain.model.CallStatus.ACTIVE;
import static com.discordia.voice.domain.model.CallStatus.ENDED;
import static com.discordia.voice.domain.model.CallStatus.MISSED;
import static com.discordia.voice.domain.model.CallStatus.REJECTED;
import static com.discordia.voice.domain.model.CallStatus.RINGING;

import com.discordia.voice.application.port.in.PrivateCallUseCase;
import com.discordia.voice.application.port.out.ContactPolicyPort;
import com.discordia.voice.application.port.out.ConversationDirectoryPort;
import com.discordia.voice.application.port.out.PrivateCallEventsPort;
import com.discordia.voice.application.port.out.PrivateCallStorePort;
import com.discordia.voice.application.port.out.VoiceRoomPort;
import com.discordia.voice.domain.exception.CallBlockedException;
import com.discordia.voice.domain.exception.CallConflictException;
import com.discordia.voice.domain.exception.CallNotFoundException;
import com.discordia.voice.domain.exception.ConversationNotFoundException;
import com.discordia.voice.domain.model.CallAccess;
import com.discordia.voice.domain.model.ContactPolicy;
import com.discordia.voice.domain.model.PrivateCall;
import com.discordia.voice.domain.model.VoiceRoom;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * Llamadas 1:1 dentro de conversaciones directas. El estado vive en Redis para que cualquier
 * instancia lo vea. Cada cambio de estado se avisa a los dos participantes (vía messaging), y el
 * cliente vuelve a consultar al recibir el aviso. Las llamadas que vencen sin respuesta se marcan
 * como perdidas al consultarse (transición perezosa, no hay job de fondo): el cliente consulta una
 * vez al vencer el timbre.
 *
 * <p>Los cambios de estado son compare-and-set: si dos operaciones compiten (por ejemplo, accept y
 * end), gana una sola y la otra vuelve a leer.
 */
@Service
public class PrivateCallService implements PrivateCallUseCase {

  /** Tiempo que suena una llamada antes de darla por perdida. */
  static final Duration RING_TIMEOUT = Duration.ofSeconds(30);

  /** Reintentos de una transición que perdió contra otra operación concurrente. */
  private static final int MAX_ATTEMPTS = 3;

  private final ConversationDirectoryPort conversations;
  private final PrivateCallStorePort calls;
  private final VoiceRoomPort rooms;
  private final PrivateCallEventsPort events;
  private final ContactPolicyPort contactPolicy;
  private final Clock clock;

  public PrivateCallService(
      ConversationDirectoryPort conversations,
      PrivateCallStorePort calls,
      VoiceRoomPort rooms,
      PrivateCallEventsPort events,
      ContactPolicyPort contactPolicy,
      Clock clock) {
    this.conversations = conversations;
    this.calls = calls;
    this.rooms = rooms;
    this.events = events;
    this.contactPolicy = contactPolicy;
    this.clock = clock;
  }

  @Override
  public CallAccess start(UUID conversationId, boolean video, String username, String accessToken) {
    String peer = conversations.peerOf(conversationId, accessToken);
    ContactPolicy policy = contactPolicy.check(username, peer);
    if (!policy.recipientExists()) {
      throw new ConversationNotFoundException("Conversation " + conversationId + " not found");
    }
    if (policy.blocked()) {
      throw new CallBlockedException("blocked");
    }

    Optional<PrivateCall> own = current(username);
    if (own.isPresent()) {
      PrivateCall call = own.get();
      if (!call.conversationId().equals(conversationId) || !canRejoin(call, username)) {
        throw new CallConflictException("busy");
      }
      return access(call, username);
    }
    if (current(peer).isPresent()) {
      throw new CallConflictException("busy");
    }

    PrivateCall call =
        new PrivateCall(
            UUID.randomUUID(), conversationId, username, peer, RINGING, video, clock.instant());
    if (!calls.create(call)) {
      return current(username)
          .filter(existing -> existing.conversationId().equals(conversationId))
          .filter(existing -> canRejoin(existing, username))
          .map(existing -> access(existing, username))
          .orElseThrow(() -> new CallConflictException("busy"));
    }
    events.callUpdated(call);
    events.callRinging(call, call.createdAt().plus(RING_TIMEOUT));
    return access(call, username);
  }

  @Override
  public Optional<PrivateCall> current(String username) {
    return calls
        .activeCallOf(username)
        .flatMap(calls::find)
        .filter(call -> !call.status().isTerminal())
        .map(this::missedIfExpired)
        .filter(call -> !call.status().isTerminal());
  }

  @Override
  public List<PrivateCall> incoming(String username) {
    return current(username)
        .filter(call -> call.status() == RINGING && call.callee().equals(username))
        .stream()
        .toList();
  }

  @Override
  public PrivateCall get(UUID callId, String username) {
    return participantCall(callId, username);
  }

  @Override
  public CallAccess accept(UUID callId, String username) {
    PrivateCall call = participantCall(callId, username);
    requireRingingCallee(call, username);

    PrivateCall active = call.withStatus(ACTIVE);
    if (!change(call, active)) {
      // Otra operación (end, reject o el vencimiento del timbre) llegó primero.
      throw new CallConflictException("Call " + callId + " is not ringing");
    }
    return access(active, username);
  }

  @Override
  public PrivateCall reject(UUID callId, String username) {
    PrivateCall call = participantCall(callId, username);
    requireRingingCallee(call, username);

    PrivateCall rejected = call.withStatus(REJECTED);
    if (!change(call, rejected)) {
      throw new CallConflictException("Call " + callId + " is not ringing");
    }
    return rejected;
  }

  @Override
  public PrivateCall end(UUID callId, String username) {
    for (int attempt = 0; attempt < MAX_ATTEMPTS; attempt++) {
      PrivateCall call = participantCall(callId, username);
      if (call.status().isTerminal()) {
        return call;
      }
      PrivateCall ended = call.withStatus(ENDED);
      if (change(call, ended)) {
        return ended;
      }
      // Cambió entre la lectura y la escritura (por ejemplo, la aceptaron): se vuelve a leer.
    }
    throw new CallConflictException("Call " + callId + " changed concurrently");
  }

  /** Aplica la transición si nadie la cambió antes y, si se aplicó, la avisa. */
  private boolean change(PrivateCall current, PrivateCall next) {
    if (!calls.transition(current, next)) {
      return false;
    }
    events.callUpdated(next);
    return true;
  }

  /** Quien llama vuelve a su llamada; quien recibe solo vuelve a una llamada ya contestada. */
  private static boolean canRejoin(PrivateCall call, String username) {
    return call.caller().equals(username) || call.status() == ACTIVE;
  }

  /** Llamada a la que pertenece el usuario. Para cualquier otro, no existe. */
  private PrivateCall participantCall(UUID callId, String username) {
    return calls
        .find(callId)
        .filter(call -> call.involves(username))
        .map(this::missedIfExpired)
        .orElseThrow(() -> new CallNotFoundException("Call " + callId + " not found"));
  }

  private PrivateCall missedIfExpired(PrivateCall call) {
    if (!call.ringingExpired(clock.instant(), RING_TIMEOUT)) {
      return call;
    }
    PrivateCall missed = call.withStatus(MISSED);
    if (change(call, missed)) {
      return missed;
    }
    // Otra instancia la cambió primero (la marcó perdida o la contestó justo a tiempo).
    return calls.find(call.callId()).orElse(missed);
  }

  private static void requireRingingCallee(PrivateCall call, String username) {
    if (!call.callee().equals(username)) {
      throw new CallConflictException("Only the callee can answer call " + call.callId());
    }
    if (call.status() != RINGING) {
      throw new CallConflictException("Call " + call.callId() + " is not ringing");
    }
  }

  private CallAccess access(PrivateCall call, String username) {
    String room = VoiceRoom.nameForCall(call.conversationId());
    return new CallAccess(call, rooms.grantAccess(room, username));
  }
}
