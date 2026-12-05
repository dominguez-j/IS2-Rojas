package com.discordia.gateway.ratelimit;

import java.nio.charset.StandardCharsets;
import org.jspecify.annotations.NonNull;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.gateway.filter.ratelimit.KeyResolver;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 100)
public class LoginRateLimitFilter implements WebFilter {

  private final KeyResolver ipKeyResolver;
  private final FailClosedRedisRateLimiter rateLimiter;
  private final boolean accountSwitcherEnabled;

  public LoginRateLimitFilter(
      @Qualifier("ipKeyResolver") KeyResolver ipKeyResolver,
      FailClosedRedisRateLimiter rateLimiter,
      @Value("${ACCOUNT_SWITCHER_ENABLED:false}") boolean accountSwitcherEnabled) {
    this.ipKeyResolver = ipKeyResolver;
    this.rateLimiter = rateLimiter;
    this.accountSwitcherEnabled = accountSwitcherEnabled;
  }

  @Override
  public Mono<Void> filter(ServerWebExchange exchange, @NonNull WebFilterChain chain) {
    String path = exchange.getRequest().getPath().pathWithinApplication().value();
    if (accountSwitcherEnabled
        && isDeviceAuth(path)
        && (exchange.getRequest().getMethod() == HttpMethod.POST
            || exchange.getRequest().getMethod() == HttpMethod.GET
            || exchange.getRequest().getMethod() == HttpMethod.DELETE)) {
      exchange.getResponse().getHeaders().setCacheControl("no-store");
      return check(exchange, chain, rateLimitKey(path));
    }
    if (exchange.getRequest().getMethod() != HttpMethod.POST
        || !("/api/v1/auth/login".equals(path)
            || "/api/v1/auth/google".equals(path)
            || "/api/v1/auth/pin".equals(path)
            || "/api/v1/auth/two-factor".equals(path)
            || "/api/v1/auth/refresh".equals(path)
            || "/api/v1/auth/logout".equals(path)
            || "/api/v1/users".equals(path)
            || "/api/v1/users/".equals(path))) {
      return chain.filter(exchange);
    }
    return check(exchange, chain, rateLimitKey(path));
  }

  private Mono<Void> check(ServerWebExchange exchange, WebFilterChain chain, String bucket) {
    return ipKeyResolver
        .resolve(exchange)
        .flatMap(ip -> rateLimiter.isAllowed(bucket, ip))
        .flatMap(decision -> decision.isAllowed() ? chain.filter(exchange) : reject(exchange));
  }

  private String rateLimitKey(String path) {
    if ("/api/v1/auth/login".equals(path)
        || "/api/v1/auth/google".equals(path)
        || "/api/v1/auth/pin".equals(path)
        || "/api/v1/auth/device/accounts/login".equals(path)
        || "/api/v1/auth/device/accounts/google".equals(path)
        || "/api/v1/auth/device/accounts/pin".equals(path)) {
      return "auth-login";
    }
    return path.startsWith("/api/v1/auth") ? "auth-session" : "users-register";
  }

  static boolean isDeviceAuth(String path) {
    return "/api/v1/auth/device".equals(path) || path.startsWith("/api/v1/auth/device/");
  }

  private Mono<Void> reject(ServerWebExchange exchange) {
    var response = exchange.getResponse();
    response.setStatusCode(HttpStatus.TOO_MANY_REQUESTS);
    response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
    byte[] body = "{\"error\":\"rate_limit_exceeded\"}".getBytes(StandardCharsets.UTF_8);
    return response.writeWith(Mono.just(response.bufferFactory().wrap(body)));
  }
}
