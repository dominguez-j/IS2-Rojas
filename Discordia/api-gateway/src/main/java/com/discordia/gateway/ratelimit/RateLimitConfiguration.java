package com.discordia.gateway.ratelimit;

import java.security.Principal;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.cloud.gateway.filter.ratelimit.KeyResolver;
import org.springframework.cloud.gateway.filter.ratelimit.RedisRateLimiter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import reactor.core.publisher.Mono;

@Configuration
public class RateLimitConfiguration {

  @Bean
  KeyResolver ipKeyResolver() {
    return exchange -> {
      var remoteAddress = exchange.getRequest().getRemoteAddress();
      if (remoteAddress != null) {
        var address = remoteAddress.getAddress();
        var clientAddress =
            address != null ? address.getHostAddress() : remoteAddress.getHostString();
        if (!clientAddress.isBlank()) {
          return Mono.just(clientAddress);
        }
      }

      var forwardedFor = exchange.getRequest().getHeaders().getFirst("X-Forwarded-For");
      if (forwardedFor != null) {
        var addresses = forwardedFor.split(",");
        var clientIndex = addresses.length > 1 ? addresses.length - 2 : 0;
        var clientAddress = addresses[clientIndex].trim();
        if (!clientAddress.isEmpty()) {
          return Mono.just(clientAddress);
        }
      }

      return Mono.error(new RateLimitUnavailableException("client_ip_unavailable"));
    };
  }

  @Bean
  @Primary
  KeyResolver authenticatedUserKeyResolver(@Qualifier("ipKeyResolver") KeyResolver ipKeyResolver) {
    return exchange ->
        exchange
            .getPrincipal()
            .map(Principal::getName)
            .filter(name -> !name.isBlank())
            .map(name -> "user:" + name)
            .switchIfEmpty(ipKeyResolver.resolve(exchange).map(ip -> "ip:" + ip));
  }

  @Bean
  InitializingBean authBuckets(RedisRateLimiter limiter) {
    return () -> {
      limiter.getConfig().put("auth-login", rateLimitConfig(1, 5));
      limiter.getConfig().put("auth-session", rateLimitConfig(5, 10));
      limiter.getConfig().put("users-register", rateLimitConfig(1, 5));
    };
  }

  private RedisRateLimiter.Config rateLimitConfig(int replenishRate, int burstCapacity) {
    return new RedisRateLimiter.Config()
        .setReplenishRate(replenishRate)
        .setBurstCapacity(burstCapacity)
        .setRequestedTokens(1);
  }
}
