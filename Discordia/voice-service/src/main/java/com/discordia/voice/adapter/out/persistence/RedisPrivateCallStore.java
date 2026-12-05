package com.discordia.voice.adapter.out.persistence;

import com.discordia.voice.application.port.out.PrivateCallStorePort;
import com.discordia.voice.domain.model.CallStatus;
import com.discordia.voice.domain.model.PrivateCall;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

/**
 * Llamadas privadas en el Redis compartido, así todas las instancias ven el mismo estado. Claves:
 *
 * <ul>
 *   <li>{@code voice:call:{callId}}: la llamada serializada en JSON.
 *   <li>{@code voice:call:user:{username}}: callId de la llamada abierta del usuario.
 * </ul>
 */
@Component
public class RedisPrivateCallStore implements PrivateCallStorePort {

  /** Una llamada abierta caduca sola si nadie la cierra. */
  static final Duration OPEN_TTL = Duration.ofHours(12);

  /** Una llamada terminada queda consultable unos minutos para que el otro participante la vea. */
  static final Duration FINISHED_TTL = Duration.ofMinutes(10);

  /**
   * Compare-and-set de la llamada en un solo viaje a Redis. Evita que un accept y un end
   * concurrentes se pisen (el que llega segundo ve otro valor y no escribe). Una llamada abierta
   * renueva los índices; una terminada libera solo los índices que todavía apuntan a ella.
   */
  static final RedisScript<Long> TRANSITION =
      new DefaultRedisScript<>(
          """
          if redis.call('GET', KEYS[1]) ~= ARGV[1] then
            return 0
          end
          redis.call('SET', KEYS[1], ARGV[2], 'EX', ARGV[3])
          for i = 2, 3 do
            if ARGV[5] == 'open' then
              redis.call('SET', KEYS[i], ARGV[4], 'EX', ARGV[3])
            elseif redis.call('GET', KEYS[i]) == ARGV[4] then
              redis.call('DEL', KEYS[i])
            end
          end
          return 1
          """,
          Long.class);

  static final RedisScript<Long> CREATE =
      new DefaultRedisScript<>(
          """
          if redis.call('EXISTS', KEYS[1], KEYS[2], KEYS[3]) > 0 then
            return 0
          end
          redis.call('SET', KEYS[1], ARGV[1], 'EX', ARGV[2])
          redis.call('SET', KEYS[2], ARGV[3], 'EX', ARGV[2])
          redis.call('SET', KEYS[3], ARGV[3], 'EX', ARGV[2])
          return 1
          """,
          Long.class);

  private static final String CALL_KEY = "voice:call:";
  private static final String USER_KEY = "voice:call:user:";

  private final StringRedisTemplate redis;
  private final ObjectMapper json;

  public RedisPrivateCallStore(StringRedisTemplate redis, ObjectMapper json) {
    this.redis = redis;
    this.json = json;
  }

  @Override
  public boolean create(PrivateCall call) {
    Long created =
        redis.execute(
            CREATE,
            List.of(callKey(call.callId()), userKey(call.caller()), userKey(call.callee())),
            toJson(call),
            String.valueOf(OPEN_TTL.toSeconds()),
            call.callId().toString());
    return Long.valueOf(1).equals(created);
  }

  @Override
  public Optional<PrivateCall> find(UUID callId) {
    return Optional.ofNullable(redis.opsForValue().get(callKey(callId))).map(this::fromJson);
  }

  @Override
  public Optional<UUID> activeCallOf(String username) {
    return Optional.ofNullable(redis.opsForValue().get(userKey(username))).map(UUID::fromString);
  }

  @Override
  public boolean transition(PrivateCall current, PrivateCall next) {
    boolean open = !next.status().isTerminal();
    Long changed =
        redis.execute(
            TRANSITION,
            List.of(callKey(next.callId()), userKey(next.caller()), userKey(next.callee())),
            toJson(current),
            toJson(next),
            String.valueOf((open ? OPEN_TTL : FINISHED_TTL).toSeconds()),
            next.callId().toString(),
            open ? "open" : "finished");
    return Long.valueOf(1).equals(changed);
  }

  private String toJson(PrivateCall call) {
    return json.writeValueAsString(StoredCall.from(call));
  }

  private PrivateCall fromJson(String text) {
    return json.readValue(text, StoredCall.class).toDomain();
  }

  private static String callKey(UUID callId) {
    return CALL_KEY + callId;
  }

  private static String userKey(String username) {
    return USER_KEY + username;
  }

  /** Forma persistida. createdAt va como texto ISO-8601 para no depender de módulos de fechas. */
  record StoredCall(
      UUID callId,
      UUID conversationId,
      String caller,
      String callee,
      CallStatus status,
      boolean video,
      String createdAt) {

    static StoredCall from(PrivateCall call) {
      return new StoredCall(
          call.callId(),
          call.conversationId(),
          call.caller(),
          call.callee(),
          call.status(),
          call.video(),
          call.createdAt().toString());
    }

    PrivateCall toDomain() {
      return new PrivateCall(
          callId, conversationId, caller, callee, status, video, Instant.parse(createdAt));
    }
  }
}
