package com.discordia.gateway.auth;

import java.time.Duration;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;

@Service
public class SessionRevocationService {

  private static final String KEY_PREFIX = "auth:revoked-session:";

  private static final Logger log = LoggerFactory.getLogger(SessionRevocationService.class);

  private final ReactiveStringRedisTemplate redis;
  private final Duration accessTokenTtl;
  private final SessionRevocationPublisher publisher;

  public SessionRevocationService(
      ReactiveStringRedisTemplate redis,
      Duration jwtAccessTtl,
      SessionRevocationPublisher publisher) {
    this.redis = redis;
    this.accessTokenTtl = jwtAccessTtl;
    this.publisher = publisher;
  }

  public Mono<Void> revoke(UUID sessionId) {
    return redis
        .opsForValue()
        .set(key(sessionId), "revoked", accessTokenTtl)
        .filter(Boolean::booleanValue)
        .switchIfEmpty(Mono.error(new RefreshTokenStoreUnavailableException()))
        .then()
        .onErrorMap(
            error -> !(error instanceof RefreshTokenStoreUnavailableException),
            error -> new RefreshTokenStoreUnavailableException())
        .doOnError(
            error ->
                log.atError()
                    .addKeyValue("event.action", "auth.session.revocation.store_failed")
                    .addKeyValue("event.outcome", "technical_failure")
                    .addKeyValue("error.type", error.getClass().getSimpleName())
                    .log("Session revocation could not be recorded in Redis"))
        .then(Mono.defer(() -> publisher.publish(sessionId)).onErrorResume(error -> Mono.empty()));
  }

  public Mono<Boolean> isRevoked(UUID sessionId) {
    return redis.hasKey(key(sessionId));
  }

  public Mono<Jwt> rejectRevoked(Jwt jwt) {
    UUID sessionId;
    try {
      sessionId = UUID.fromString(jwt.getClaimAsString("sid"));
    } catch (RuntimeException error) {
      return Mono.error(new BadJwtException("Access token sin session id valido"));
    }

    return isRevoked(sessionId)
        .flatMap(
            revoked ->
                revoked
                    ? Mono.error(new BadJwtException("La sesion fue revocada"))
                    : Mono.just(jwt))
        .onErrorMap(
            error -> !(error instanceof BadJwtException),
            error -> new BadJwtException("No se pudo verificar la sesion", error));
  }

  private String key(UUID sessionId) {
    return KEY_PREFIX + sessionId;
  }
}
