package com.discordia.gateway.auth;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;

@Service
public class RefreshTokenService {

  private static final String KEY_PREFIX = "auth:v4:refresh:";
  private static final SecureRandom RANDOM = new SecureRandom();

  private final ReactiveStringRedisTemplate redis;
  private final Duration ttl;
  private final SessionRevocationService sessionRevocationService;

  public RefreshTokenService(
      ReactiveStringRedisTemplate redis,
      @Value("${JWT_REFRESH_TTL:P30D}") Duration jwtRefreshTtl,
      SessionRevocationService sessionRevocationService) {
    if (jwtRefreshTtl.isNegative()
        || jwtRefreshTtl.isZero()
        || jwtRefreshTtl.compareTo(Duration.ofDays(90)) > 0) {
      throw new IllegalArgumentException("JWT_REFRESH_TTL debe estar entre 1 segundo y 90 dias");
    }
    this.redis = redis;
    this.ttl = jwtRefreshTtl;
    this.sessionRevocationService = sessionRevocationService;
  }

  public Mono<String> issue(AuthenticatedSession session) {
    VerifiedUser user = session.user();
    String token = newToken();
    String tokenKey = key(token);
    String value =
        encodeUsername(user.username()) + ":" + user.role().name() + ":" + session.sessionId();
    return redis
        .opsForValue()
        .set(tokenKey, value, ttl)
        .filter(Boolean::booleanValue)
        .switchIfEmpty(Mono.error(new RefreshTokenStoreUnavailableException()))
        .flatMap(
            ignored ->
                redis
                    .opsForSet()
                    .add(userTokensKey(user.username()), tokenKey)
                    .then(redis.expire(userTokensKey(user.username()), ttl))
                    .filter(Boolean::booleanValue)
                    .switchIfEmpty(Mono.error(new RefreshTokenStoreUnavailableException())))
        .thenReturn(token)
        .onErrorMap(
            error -> !(error instanceof RefreshTokenStoreUnavailableException),
            error -> new RefreshTokenStoreUnavailableException());
  }

  public Mono<AuthenticatedSession> rotate(String token) {
    String tokenKey = key(token);
    return redis
        .opsForValue()
        .getAndDelete(tokenKey)
        .switchIfEmpty(Mono.error(new InvalidRefreshTokenException()))
        .map(this::parseSession)
        .flatMap(
            session ->
                sessionRevocationService
                    .isRevoked(session.sessionId())
                    .flatMap(
                        revoked ->
                            revoked
                                ? Mono.error(new InvalidRefreshTokenException())
                                : redis
                                    .opsForSet()
                                    .remove(userTokensKey(session.user().username()), tokenKey)
                                    .thenReturn(session)))
        .onErrorMap(
            error ->
                !(error instanceof InvalidRefreshTokenException)
                    && !(error instanceof RefreshTokenStoreUnavailableException),
            error -> new RefreshTokenStoreUnavailableException());
  }

  public Mono<AuthenticatedSession> revoke(String token) {
    String tokenKey = key(token);
    return redis
        .opsForValue()
        .getAndDelete(tokenKey)
        .switchIfEmpty(Mono.error(new InvalidRefreshTokenException()))
        .flatMap(
            value -> {
              AuthenticatedSession session = parseSession(value);
              return redis
                  .opsForSet()
                  .remove(userTokensKey(session.user().username()), tokenKey)
                  .thenReturn(session);
            })
        .onErrorMap(
            error -> !(error instanceof InvalidRefreshTokenException),
            error -> new RefreshTokenStoreUnavailableException());
  }

  public Mono<Void> revokeAll(String username) {
    String indexKey = userTokensKey(username);
    return redis
        .opsForSet()
        .members(indexKey)
        .flatMap(
            tokenKey ->
                redis
                    .opsForValue()
                    .get(tokenKey)
                    .map(this::parseSession)
                    .flatMap(session -> sessionRevocationService.revoke(session.sessionId()))
                    .then(redis.delete(tokenKey)))
        .then(redis.delete(indexKey))
        .then()
        .onErrorMap(error -> new RefreshTokenStoreUnavailableException());
  }

  public long ttlSeconds() {
    return ttl.toSeconds();
  }

  private String newToken() {
    byte[] bytes = new byte[32];
    RANDOM.nextBytes(bytes);
    return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
  }

  private String key(String token) {
    return KEY_PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(sha256(token));
  }

  private String userTokensKey(String username) {
    return "auth:v4:user-refresh:" + encodeUsername(username);
  }

  private String encodeUsername(String username) {
    return Base64.getUrlEncoder()
        .withoutPadding()
        .encodeToString(username.getBytes(StandardCharsets.UTF_8));
  }

  private byte[] sha256(String value) {
    try {
      return MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
    } catch (java.security.NoSuchAlgorithmException error) {
      throw new IllegalStateException(error);
    }
  }

  private AuthenticatedSession parseSession(String value) {
    String[] fields = value.split(":", 3);
    try {
      String username =
          new String(Base64.getUrlDecoder().decode(fields[0]), StandardCharsets.UTF_8);
      PlatformRole role = PlatformRole.valueOf(fields[1]);
      UUID sessionId = UUID.fromString(fields[2]);
      return new AuthenticatedSession(new VerifiedUser(username, role), sessionId);
    } catch (RuntimeException error) {
      throw new RefreshTokenStoreUnavailableException();
    }
  }
}
