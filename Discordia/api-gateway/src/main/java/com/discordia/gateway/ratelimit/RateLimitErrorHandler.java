package com.discordia.gateway.ratelimit;

import java.nio.charset.StandardCharsets;
import org.jspecify.annotations.NonNull;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebExceptionHandler;
import reactor.core.publisher.Mono;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RateLimitErrorHandler implements WebExceptionHandler {

  @Override
  public Mono<Void> handle(@NonNull ServerWebExchange exchange, @NonNull Throwable error) {
    if (!(error instanceof RateLimitUnavailableException unavailable)) {
      return Mono.error(error);
    }
    var response = exchange.getResponse();
    if (response.isCommitted()) {
      return Mono.error(error);
    }
    String path = exchange.getRequest().getPath().pathWithinApplication().value();
    response.setStatusCode(
        LoginRateLimitFilter.isDeviceAuth(path)
            ? HttpStatus.SERVICE_UNAVAILABLE
            : HttpStatus.INTERNAL_SERVER_ERROR);
    response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
    byte[] body =
        ("{\"error\":\"" + unavailable.getCode() + "\"}").getBytes(StandardCharsets.UTF_8);
    return response.writeWith(Mono.just(response.bufferFactory().wrap(body)));
  }
}
