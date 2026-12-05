package com.discordia.gateway.auth;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.UUID;
import java.util.function.Function;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;

/**
 * Desafíos del segundo paso del login con 2FA, guardados en Redis con vencimiento corto.
 *
 * <p>Un desafío solo se crea después de verificar la contraseña y es de un solo uso. Cada intento
 * se cuenta antes de consultar a users-service, así que pedidos simultáneos no pueden superar el
 * máximo; al agotarlo el desafío se borra y hay que volver a ingresar la contraseña. En Redis solo
 * se guarda el hash del token.
 */
@Service
public class TwoFactorChallengeService {

  private static final String CHALLENGE_PREFIX = "auth:v1:2fa-challenge:";
  private static final String ATTEMPTS_PREFIX = "auth:v1:2fa-attempts:";
  private static final SecureRandom RANDOM = new SecureRandom();

  private final ReactiveStringRedisTemplate redis;
  private final Duration ttl;
  private final int maxAttempts;

  public TwoFactorChallengeService(
      ReactiveStringRedisTemplate redis,
      @Value("${TWO_FACTOR_CHALLENGE_TTL:PT5M}") Duration ttl,
      @Value("${TWO_FACTOR_MAX_ATTEMPTS:5}") int maxAttempts) {
    if (ttl.isNegative() || ttl.isZero() || ttl.compareTo(Duration.ofMinutes(15)) > 0) {
      throw new IllegalArgumentException(
          "TWO_FACTOR_CHALLENGE_TTL debe estar entre 1 segundo y 15 minutos");
    }
    if (maxAttempts < 1) {
      throw new IllegalArgumentException("TWO_FACTOR_MAX_ATTEMPTS debe ser positivo");
    }
    this.redis = redis;
    this.ttl = ttl;
    this.maxAttempts = maxAttempts;
  }

  public Mono<TwoFactorChallengeResponse> create(VerifiedUser user) {
    return create("", encodeUser(user));
  }

  public Mono<TwoFactorChallengeResponse> createForDevice(
      VerifiedUser user, UUID installation, boolean allowCreate) {
    return create(installation + ":", (allowCreate ? "1:" : "0:") + encodeUser(user));
  }

  private Mono<TwoFactorChallengeResponse> create(String scope, String value) {
    String token = newToken();
    return redis
        .opsForValue()
        .set(CHALLENGE_PREFIX + scope + hash(token), value, ttl)
        .filter(Boolean::booleanValue)
        .switchIfEmpty(Mono.error(new TwoFactorChallengeStoreUnavailableException()))
        .thenReturn(new TwoFactorChallengeResponse(token, ttl.toSeconds()))
        .onErrorMap(
            error -> !(error instanceof TwoFactorChallengeStoreUnavailableException),
            error -> new TwoFactorChallengeStoreUnavailableException());
  }

  /**
   * Ejecuta {@code verification} con el usuario del desafío y lo consume si sale bien. Un código
   * incorrecto deja el desafío vivo hasta agotar los intentos.
   */
  public <T> Mono<T> attempt(String token, Function<VerifiedUser, Mono<T>> verification) {
    return attempt("", token, this::parseUser, verification);
  }

  public record DeviceChallenge(VerifiedUser user, boolean allowCreate) {}

  public <T> Mono<T> attemptForDevice(
      UUID installation, String token, Function<DeviceChallenge, Mono<T>> verification) {
    return attempt(
        installation + ":",
        token,
        value -> new DeviceChallenge(parseUser(value.substring(2)), value.startsWith("1:")),
        verification);
  }

  private <C, T> Mono<T> attempt(
      String scope, String token, Function<String, C> parse, Function<C, Mono<T>> verification) {
    String tokenHash = hash(token);
    String challengeKey = CHALLENGE_PREFIX + scope + tokenHash;
    String attemptsKey = ATTEMPTS_PREFIX + scope + tokenHash;
    return redis
        .opsForValue()
        .get(challengeKey)
        .switchIfEmpty(Mono.error(invalid()))
        .map(parse)
        .flatMap(user -> countAttempt(challengeKey, attemptsKey).thenReturn(user))
        .flatMap(
            user ->
                verification
                    .apply(user)
                    .onErrorResume(
                        InvalidTwoFactorCodeException.class,
                        error -> onInvalidCode(challengeKey, attemptsKey, error)))
        .flatMap(result -> consume(challengeKey, attemptsKey).thenReturn(result))
        .onErrorMap(
            error ->
                !(error instanceof InvalidTwoFactorChallengeException)
                    && !(error instanceof InvalidTwoFactorCodeException)
                    && !(error instanceof IdentityServiceUnavailableException)
                    && !(error instanceof TwoFactorChallengeStoreUnavailableException),
            error -> new TwoFactorChallengeStoreUnavailableException());
  }

  public long ttlSeconds() {
    return ttl.toSeconds();
  }

  private Mono<Long> countAttempt(String challengeKey, String attemptsKey) {
    return redis
        .opsForValue()
        .increment(attemptsKey)
        .flatMap(
            attempts ->
                attempts == 1
                    ? redis.expire(attemptsKey, ttl).thenReturn(attempts)
                    : Mono.just(attempts))
        .flatMap(
            attempts ->
                attempts > maxAttempts
                    ? redis
                        .delete(challengeKey, attemptsKey)
                        .then(
                            Mono.error(
                                new InvalidTwoFactorChallengeException(
                                    InvalidTwoFactorChallengeException.ATTEMPTS_EXCEEDED)))
                    : Mono.just(attempts));
  }

  private <T> Mono<T> onInvalidCode(
      String challengeKey, String attemptsKey, InvalidTwoFactorCodeException error) {
    return redis
        .opsForValue()
        .get(attemptsKey)
        .map(Long::parseLong)
        .defaultIfEmpty(0L)
        .flatMap(
            attempts ->
                attempts >= maxAttempts
                    ? redis
                        .delete(challengeKey, attemptsKey)
                        .then(
                            Mono.error(
                                new InvalidTwoFactorChallengeException(
                                    InvalidTwoFactorChallengeException.ATTEMPTS_EXCEEDED)))
                    : Mono.error(error));
  }

  /** Si otro pedido ya consumió el desafío, este no puede emitir una segunda sesión. */
  private Mono<Void> consume(String challengeKey, String attemptsKey) {
    return redis
        .opsForValue()
        .getAndDelete(challengeKey)
        .switchIfEmpty(Mono.error(invalid()))
        .then(redis.delete(attemptsKey))
        .then();
  }

  private VerifiedUser parseUser(String value) {
    String[] fields = value.split(":", 2);
    try {
      String username =
          new String(Base64.getUrlDecoder().decode(fields[0]), StandardCharsets.UTF_8);
      return new VerifiedUser(username, PlatformRole.valueOf(fields[1]));
    } catch (RuntimeException error) {
      throw new TwoFactorChallengeStoreUnavailableException();
    }
  }

  private static InvalidTwoFactorChallengeException invalid() {
    return new InvalidTwoFactorChallengeException(InvalidTwoFactorChallengeException.INVALID);
  }

  private String newToken() {
    byte[] bytes = new byte[32];
    RANDOM.nextBytes(bytes);
    return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
  }

  private String hash(String token) {
    try {
      byte[] digest =
          MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
      return Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
    } catch (java.security.NoSuchAlgorithmException error) {
      throw new IllegalStateException(error);
    }
  }

  private String encodeUser(VerifiedUser user) {
    return Base64.getUrlEncoder()
            .withoutPadding()
            .encodeToString(user.username().getBytes(StandardCharsets.UTF_8))
        + ":"
        + user.role().name();
  }
}
