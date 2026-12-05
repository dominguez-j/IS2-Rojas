package com.discordia.gateway.ratelimit;

import java.util.Map;
import org.jspecify.annotations.NonNull;
import org.springframework.cloud.gateway.filter.ratelimit.RateLimiter;
import org.springframework.cloud.gateway.filter.ratelimit.RedisRateLimiter;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

@Component
@Primary
public class FailClosedRedisRateLimiter implements RateLimiter<RedisRateLimiter.Config> {

  private final RedisRateLimiter delegate;

  public FailClosedRedisRateLimiter(RedisRateLimiter delegate) {
    this.delegate = delegate;
    this.delegate.setIncludeHeaders(true);
  }

  @Override
  public Mono<Response> isAllowed(@NonNull String routeId, @NonNull String id) {
    return delegate
        .isAllowed(routeId, id)
        .flatMap(
            response ->
                "-1".equals(response.getHeaders().get(delegate.getRemainingHeader()))
                    ? Mono.error(new RateLimitUnavailableException("rate_limit_unavailable"))
                    : Mono.just(response));
  }

  @Override
  public Class<RedisRateLimiter.Config> getConfigClass() {
    return delegate.getConfigClass();
  }

  @Override
  public RedisRateLimiter.Config newConfig() {
    return delegate.newConfig();
  }

  @Override
  public Map<String, RedisRateLimiter.Config> getConfig() {
    return delegate.getConfig();
  }
}
