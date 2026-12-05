package com.discordia.gateway.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.ReactiveSetOperations;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.data.redis.core.ReactiveValueOperations;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

class RefreshTokenServiceTest {

  private ReactiveStringRedisTemplate redis;
  private ReactiveValueOperations<String, String> values;
  private ReactiveSetOperations<String, String> sets;
  private RefreshTokenService service;
  private SessionRevocationService revocations;
  private final UUID sessionId = UUID.randomUUID();

  @SuppressWarnings({"rawtypes", "unchecked"})
  @BeforeEach
  void setUp() {
    redis = mock(ReactiveStringRedisTemplate.class);
    values = mock(ReactiveValueOperations.class);
    sets = mock(ReactiveSetOperations.class);
    when(redis.opsForValue()).thenReturn(values);
    when(redis.opsForSet()).thenReturn(sets);
    revocations = mock(SessionRevocationService.class);
    service = new RefreshTokenService(redis, Duration.ofDays(30), revocations);
  }

  @Test
  void storesUsernameAndRoleInVersionedNamespace() {
    when(values.set(anyString(), anyString(), any(Duration.class))).thenReturn(Mono.just(true));
    when(sets.add(anyString(), anyString())).thenReturn(Mono.just(1L));
    when(redis.expire(anyString(), any(Duration.class))).thenReturn(Mono.just(true));

    String token =
        service
            .issue(
                new AuthenticatedSession(new VerifiedUser("Mateo", PlatformRole.STAFF), sessionId))
            .block();

    String encodedUsername =
        Base64.getUrlEncoder()
            .withoutPadding()
            .encodeToString("mateo".getBytes(StandardCharsets.UTF_8));
    assertThat(token).isNotBlank();
    verify(values)
        .set(
            org.mockito.ArgumentMatchers.startsWith("auth:v4:refresh:"),
            eq(encodedUsername + ":STAFF:" + sessionId),
            eq(Duration.ofDays(30)));
    verify(sets)
        .add(
            eq("auth:v4:user-refresh:" + encodedUsername),
            org.mockito.ArgumentMatchers.startsWith("auth:v4:refresh:"));
  }

  @Test
  void rotatesTokenBackIntoUsernameIdentity() {
    String encodedUsername =
        Base64.getUrlEncoder()
            .withoutPadding()
            .encodeToString("mateo".getBytes(StandardCharsets.UTF_8));
    when(values.getAndDelete(anyString()))
        .thenReturn(Mono.just(encodedUsername + ":STAFF:" + sessionId));
    when(sets.remove(anyString(), anyString())).thenReturn(Mono.just(1L));
    when(revocations.isRevoked(sessionId)).thenReturn(Mono.just(false));

    AuthenticatedSession session = service.rotate("old-token").block();

    assertThat(session)
        .isEqualTo(
            new AuthenticatedSession(new VerifiedUser("mateo", PlatformRole.STAFF), sessionId));
  }

  @Test
  void revokesAllTokensIndexedByUsername() {
    String encodedUsername =
        Base64.getUrlEncoder()
            .withoutPadding()
            .encodeToString("mateo".getBytes(StandardCharsets.UTF_8));
    String indexKey = "auth:v4:user-refresh:" + encodedUsername;
    UUID secondSessionId = UUID.randomUUID();
    when(sets.members(indexKey)).thenReturn(Flux.just("token-key-1", "token-key-2"));
    when(values.get("token-key-1")).thenReturn(Mono.just(encodedUsername + ":USER:" + sessionId));
    when(values.get("token-key-2"))
        .thenReturn(Mono.just(encodedUsername + ":USER:" + secondSessionId));
    when(revocations.revoke(sessionId)).thenReturn(Mono.empty());
    when(revocations.revoke(secondSessionId)).thenReturn(Mono.empty());
    when(redis.delete(anyString())).thenReturn(Mono.just(1L));

    service.revokeAll("mateo").block();

    verify(revocations).revoke(sessionId);
    verify(revocations).revoke(secondSessionId);
    verify(redis).delete("token-key-1");
    verify(redis).delete("token-key-2");
    verify(redis).delete(indexKey);
  }

  @Test
  void rejectsRefreshFromRevokedSession() {
    when(values.getAndDelete(anyString())).thenReturn(Mono.just("bWF0ZW8:USER:" + sessionId));
    when(revocations.isRevoked(sessionId)).thenReturn(Mono.just(true));

    org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.rotate("token").block())
        .isInstanceOf(InvalidRefreshTokenException.class);
  }

  @Test
  void rejectsConsumedOrExpiredToken() {
    when(values.getAndDelete(anyString())).thenReturn(Mono.empty());

    org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.rotate("token").block())
        .isInstanceOf(InvalidRefreshTokenException.class);
  }

  @Test
  void rejectsMalformedStoredSession() {
    when(values.getAndDelete(anyString())).thenReturn(Mono.just("bWF0ZW8"));

    org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.rotate("token").block())
        .isInstanceOf(RefreshTokenStoreUnavailableException.class);
  }

  @Test
  void revokesTokenUsingUsernameAndReturnsItsSession() {
    when(values.getAndDelete(anyString())).thenReturn(Mono.just("bWF0ZW8:USER:" + sessionId));
    when(sets.remove(anyString(), anyString())).thenReturn(Mono.just(1L));

    assertThat(service.revoke("token").block())
        .isEqualTo(new AuthenticatedSession(new VerifiedUser("mateo"), sessionId));
    verify(sets).remove(eq("auth:v4:user-refresh:bWF0ZW8"), anyString());
  }
}
