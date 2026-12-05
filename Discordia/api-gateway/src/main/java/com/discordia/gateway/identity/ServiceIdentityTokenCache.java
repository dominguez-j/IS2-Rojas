package com.discordia.gateway.identity;

import java.time.Clock;
import java.time.Duration;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

/** Shares a token and its in-flight refresh per configured audience for one provider identity. */
@Component
public final class ServiceIdentityTokenCache {

  private static final Duration REFRESH_MARGIN = Duration.ofMinutes(1);

  private final ServiceIdentityTokenProvider provider;
  private final Clock clock;
  private final ConcurrentMap<String, Mono<ServiceIdentityToken>> tokens =
      new ConcurrentHashMap<>();

  @Autowired
  public ServiceIdentityTokenCache(ServiceIdentityTokenProvider provider) {
    this(provider, Clock.systemUTC());
  }

  ServiceIdentityTokenCache(ServiceIdentityTokenProvider provider, Clock clock) {
    this.provider = provider;
    this.clock = clock;
  }

  public Mono<ServiceIdentityToken> get(String audience) {
    return tokens.computeIfAbsent(audience, this::cacheFor);
  }

  private Mono<ServiceIdentityToken> cacheFor(String audience) {
    return Mono.defer(() -> provider.issue(audience))
        .switchIfEmpty(Mono.error(new IllegalStateException("Service identity was not issued")))
        .map(
            token -> {
              if (requiresRefresh(token)) {
                throw new IllegalStateException(
                    "Service identity expires within the refresh margin");
              }
              return token;
            })
        .cacheInvalidateIf(this::requiresRefresh);
  }

  private boolean requiresRefresh(ServiceIdentityToken token) {
    return !token.expiresAt().isAfter(clock.instant().plus(REFRESH_MARGIN));
  }
}
