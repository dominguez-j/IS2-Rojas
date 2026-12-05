package com.discordia.gateway.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import reactor.core.publisher.Mono;
import reactor.core.publisher.Sinks;

class ServiceIdentityTokenCacheTest {

  private static final Instant NOW = Instant.parse("2026-11-20T12:00:00Z");
  private static final Duration WAIT = Duration.ofSeconds(5);
  private static final String NS = "https://notifications.example";

  @Test
  void sharesOneInFlightIssuanceForConcurrentSubscribers() throws Exception {
    var calls = new AtomicInteger();
    var issuance = Sinks.<ServiceIdentityToken>one();
    var cache =
        new ServiceIdentityTokenCache(
            audience -> {
              calls.incrementAndGet();
              return issuance.asMono();
            },
            clock());
    var first = cache.get(NS).toFuture();
    var second = cache.get(NS).toFuture();
    assertThat(calls).hasValue(1);

    var token = token("synthetic-concurrent", 600);
    assertThat(issuance.tryEmitValue(token)).isEqualTo(Sinks.EmitResult.OK);
    assertThat(first.get(5, TimeUnit.SECONDS)).isSameAs(token);
    assertThat(second.get(5, TimeUnit.SECONDS)).isSameAs(token);
  }

  @Test
  void cachesPerAudienceAndRefreshesAtTheMargin() {
    var clock = clock();
    var calls = new AtomicInteger();
    var cache =
        new ServiceIdentityTokenCache(
            audience ->
                Mono.just(
                    new ServiceIdentityToken(
                        audience + "/" + calls.incrementAndGet(),
                        clock.instant().plusSeconds(600))),
            clock);
    var first = cache.get(NS).block(WAIT);
    var other = cache.get("api://other-audience").block(WAIT);
    assertThat(first).isNotEqualTo(other);
    assertThat(calls).hasValue(2);

    when(clock.instant()).thenReturn(NOW.plusSeconds(539));
    assertThat(cache.get(NS).block(WAIT)).isSameAs(first);
    assertThat(calls).hasValue(2);

    when(clock.instant()).thenReturn(NOW.plusSeconds(540));
    var renewed = cache.get(NS).block(WAIT);
    assertThat(renewed).isNotEqualTo(first);
    assertThat(cache.get(NS).block(WAIT)).isSameAs(renewed);
    assertThat(calls).hasValue(3);
  }

  @Test
  void doesNotCacheProviderFailuresOrAcceptTokensPastTheUsableMargin() {
    var calls = new AtomicInteger();
    var valid = token("synthetic-recovered", 600);
    var cache =
        new ServiceIdentityTokenCache(
            audience ->
                switch (calls.getAndIncrement()) {
                  case 0 -> Mono.error(new IllegalStateException("provider unavailable"));
                  case 1 -> Mono.empty();
                  case 2 -> Mono.just(token("synthetic-expired", -1));
                  case 3 -> Mono.just(token("synthetic-short", 30));
                  default -> Mono.just(valid);
                },
            clock());

    for (var message :
        new String[] {
          "provider unavailable", "was not issued", "refresh margin", "refresh margin"
        }) {
      assertThatThrownBy(() -> cache.get(NS).block(WAIT))
          .isInstanceOf(IllegalStateException.class)
          .hasMessageContaining(message);
    }
    assertThat(cache.get(NS).block(WAIT)).isSameAs(valid);
    assertThat(cache.get(NS).block(WAIT)).isSameAs(valid);
    assertThat(calls).hasValue(5);
  }

  @Test
  void omitsTheCredentialFromDiagnostics() {
    var token = token("sensitive-fixture", 600);
    assertThat(token.toString())
        .doesNotContain(token.value())
        .contains(token.expiresAt().toString());
    assertThatThrownBy(() -> token(" ", 600)).isInstanceOf(IllegalArgumentException.class);
  }

  private Clock clock() {
    var clock = mock(Clock.class);
    when(clock.instant()).thenReturn(NOW);
    return clock;
  }

  private ServiceIdentityToken token(String value, long lifetimeSeconds) {
    return new ServiceIdentityToken(value, NOW.plusSeconds(lifetimeSeconds));
  }
}
