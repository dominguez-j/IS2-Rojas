package com.discordia.gateway.bis;

import org.springframework.cloud.gateway.filter.GatewayFilter;
import org.springframework.cloud.gateway.filter.factory.AbstractGatewayFilterFactory;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Mono;

@Component
public class BisCloudRunAuthGatewayFilterFactory
    extends AbstractGatewayFilterFactory<BisCloudRunAuthGatewayFilterFactory.Config> {

  private final BisCloudRunIdentity identity;

  BisCloudRunAuthGatewayFilterFactory(BisCloudRunIdentity identity) {
    super(Config.class);
    this.identity = identity;
  }

  @Override
  public GatewayFilter apply(Config config) {
    return (exchange, chain) -> {
      if (!identity.enabled()) {
        return Mono.error(new ResponseStatusException(HttpStatus.NOT_FOUND));
      }
      return exchange
          .getPrincipal()
          .ofType(JwtAuthenticationToken.class)
          .filter(JwtAuthenticationToken::isAuthenticated)
          .switchIfEmpty(Mono.error(new ResponseStatusException(HttpStatus.UNAUTHORIZED)))
          .flatMap(
              user ->
                  serviceToken()
                      .flatMap(
                          token -> {
                            var request =
                                exchange
                                    .getRequest()
                                    .mutate()
                                    .headers(
                                        headers -> {
                                          headers.setBearerAuth(token);
                                          headers.set(
                                              "X-Serverless-Authorization", "Bearer " + token);
                                          headers.set("X-Download-Actor", user.getName());
                                        })
                                    .build();
                            return chain.filter(exchange.mutate().request(request).build());
                          }));
    };
  }

  private Mono<String> serviceToken() {
    return identity
        .get()
        .filter(token -> !token.isBlank())
        .switchIfEmpty(Mono.error(new IllegalStateException("Empty service identity")))
        .onErrorMap(
            error ->
                new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE, "BIS service identity unavailable"));
  }

  public static class Config {}
}
