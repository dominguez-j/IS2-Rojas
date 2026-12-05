package com.discordia.gateway.auth.device;

import com.discordia.gateway.auth.AuthenticatedSession;
import com.discordia.gateway.auth.PlatformRole;
import com.discordia.gateway.auth.VerifiedUser;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

@Component
public class LinkedDeviceSessions {

  public static final String MODE_CLAIM = "session_mode";
  public static final String MODE = "linked_device";
  public static final String INSTALLATION_CLAIM = "device_installation_id";

  private static final RedisScript<String> GENERATION =
      RedisScript.of(
          """
      local current = redis.call('GET', KEYS[1])
      if current then return current end
      redis.call('PSETEX', KEYS[1], ARGV[2], ARGV[1])
      return ARGV[1]
      """,
          String.class);
  private static final RedisScript<Long> ISSUE =
      RedisScript.of(
          """
      if redis.call('GET', KEYS[1]) ~= ARGV[1] then return 0 end
      redis.call('PEXPIRE', KEYS[1], ARGV[3])
      redis.call('PSETEX', KEYS[2], ARGV[3], ARGV[1] .. ':' .. ARGV[2])
      return 1
      """,
          Long.class);
  private static final RedisScript<String> LOOKUP =
      RedisScript.of(
          """
      local generation = redis.call('GET', KEYS[1])
      local session = redis.call('GET', KEYS[2])
      if not generation or not session then return nil end
      local prefix = generation .. ':'
      if string.sub(session, 1, #prefix) ~= prefix then return nil end
      if ARGV[1] ~= '' then
        redis.call('PEXPIRE', KEYS[1], ARGV[1])
        redis.call('PEXPIRE', KEYS[2], ARGV[1])
      end
      return string.sub(session, #prefix + 1)
      """,
          String.class);

  private final ReactiveStringRedisTemplate redis;
  private final String ttlMillis;
  private final Duration timeout;

  LinkedDeviceSessions(
      ReactiveStringRedisTemplate redis,
      @Value("${JWT_REFRESH_TTL:P30D}") Duration ttl,
      @Value("${DEVICE_ACCOUNTS_IO_TIMEOUT:PT2S}") Duration timeout) {
    if (ttl.toMillis() < 1 || timeout.isZero() || timeout.isNegative()) {
      throw new IllegalArgumentException("Linked session TTL and timeout must be positive");
    }
    this.redis = redis;
    this.ttlMillis = Long.toString(ttl.toMillis());
    this.timeout = timeout;
  }

  Mono<String> generation(String username) {
    return redis
        .execute(
            GENERATION,
            List.of(generationKey(username)),
            List.of(UUID.randomUUID().toString(), ttlMillis))
        .single()
        .timeout(timeout);
  }

  Mono<Boolean> issue(AuthenticatedSession session, String generation) {
    String username = session.user().username();
    return redis
        .execute(
            ISSUE,
            keys(username, session.sessionId()),
            List.of(generation, session.user().role().name(), ttlMillis))
        .single()
        .map(result -> result == 1L)
        .timeout(timeout);
  }

  Mono<AuthenticatedSession> lookup(String username, UUID sid, boolean extend) {
    return redis
        .execute(LOOKUP, keys(username, sid), List.of(extend ? ttlMillis : ""))
        .singleOrEmpty()
        .map(
            role ->
                new AuthenticatedSession(
                    new VerifiedUser(username, PlatformRole.valueOf(role)), sid))
        .timeout(timeout);
  }

  Mono<Void> revoke(String username, UUID sid) {
    return redis.delete(sessionKey(username, sid)).timeout(timeout).then();
  }

  public Mono<Void> revokeAll(String username) {
    return redis
        .delete(generationKey(new VerifiedUser(username).username()))
        .timeout(timeout)
        .then();
  }

  public Mono<Jwt> rejectInactive(Jwt jwt) {
    return Mono.defer(
            () -> lookup(jwt.getSubject(), UUID.fromString(jwt.getClaimAsString("sid")), false))
        .onErrorMap(error -> new BadJwtException("No se pudo verificar la sesion vinculada", error))
        .switchIfEmpty(Mono.error(new BadJwtException("La sesion vinculada ya no esta activa")))
        .thenReturn(jwt);
  }

  private static List<String> keys(String username, UUID sid) {
    return List.of(generationKey(username), sessionKey(username, sid));
  }

  static String generationKey(String username) {
    return "auth:linked:{" + username + "}:generation";
  }

  static String sessionKey(String username, UUID sid) {
    return "auth:linked:{" + username + "}:session:" + sid;
  }
}
