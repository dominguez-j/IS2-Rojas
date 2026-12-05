package com.discordia.gateway.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.net.InetSocketAddress;
import java.security.Principal;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.cloud.gateway.filter.ratelimit.RateLimiter;
import org.springframework.cloud.gateway.filter.ratelimit.RedisRateLimiter;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import reactor.core.publisher.Mono;

class RateLimitComponentsTest {

  @Test
  void usaLaIpRemotaComoClave() {
    var exchange =
        MockServerWebExchange.from(
            MockServerHttpRequest.get("/api/v1/users/1")
                .remoteAddress(new InetSocketAddress("127.0.0.1", 12345)));

    assertThat(new RateLimitConfiguration().ipKeyResolver().resolve(exchange).block())
        .isEqualTo("127.0.0.1");
  }

  @Test
  void usaLaIpReenviadaAunqueSpringLaMantengaSinResolver() {
    var exchange =
        MockServerWebExchange.from(
            MockServerHttpRequest.get("/api/v1/users/1")
                .remoteAddress(InetSocketAddress.createUnresolved("203.0.113.10", 443)));

    assertThat(new RateLimitConfiguration().ipKeyResolver().resolve(exchange).block())
        .isEqualTo("203.0.113.10");
  }

  @Test
  void usaLaIpDelClienteReenviadaPorGoogleCloud() {
    var exchange =
        MockServerWebExchange.from(
            MockServerHttpRequest.get("/api/v1/users/1")
                .header("X-Forwarded-For", "203.0.113.10, 35.191.0.1"));

    assertThat(new RateLimitConfiguration().ipKeyResolver().resolve(exchange).block())
        .isEqualTo("203.0.113.10");
  }

  @Test
  void ignoraValoresAntepuestosAlClientePorElSolicitante() {
    var exchange =
        MockServerWebExchange.from(
            MockServerHttpRequest.get("/api/v1/users/1")
                .header("X-Forwarded-For", "198.51.100.25, 203.0.113.10, 35.191.0.1"));

    assertThat(new RateLimitConfiguration().ipKeyResolver().resolve(exchange).block())
        .isEqualTo("203.0.113.10");
  }

  @Test
  void rechazaSiFaltaLaIp() {
    var exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/api/v1/users/1"));

    assertThatThrownBy(() -> new RateLimitConfiguration().ipKeyResolver().resolve(exchange).block())
        .isInstanceOf(RateLimitUnavailableException.class)
        .hasMessage("client_ip_unavailable");
  }

  @Test
  void usaElUsuarioAutenticadoComoClaveDeRutasProtegidas() {
    var exchange =
        MockServerWebExchange.builder(MockServerHttpRequest.get("/api/v1/users/1"))
            .principal((Principal) () -> "g2.discordia")
            .build();
    var configuration = new RateLimitConfiguration();

    assertThat(
            configuration
                .authenticatedUserKeyResolver(configuration.ipKeyResolver())
                .resolve(exchange)
                .block())
        .isEqualTo("user:g2.discordia");
  }

  @Test
  void usaLaIpComoFallbackSiNoHayUsuarioAutenticado() {
    var exchange =
        MockServerWebExchange.from(
            MockServerHttpRequest.get("/api/v1/users/1")
                .remoteAddress(new InetSocketAddress("127.0.0.1", 12345)));
    var configuration = new RateLimitConfiguration();

    assertThat(
            configuration
                .authenticatedUserKeyResolver(configuration.ipKeyResolver())
                .resolve(exchange)
                .block())
        .isEqualTo("ip:127.0.0.1");
  }

  @Test
  void conservaLaDecisionDelLimitadorIntegrado() {
    var delegate = mock(RedisRateLimiter.class);
    var accepted = new RateLimiter.Response(true, Map.of("X-RateLimit-Remaining", "4"));
    var rejected = new RateLimiter.Response(false, Map.of("X-RateLimit-Remaining", "0"));
    when(delegate.getRemainingHeader()).thenReturn("X-RateLimit-Remaining");
    when(delegate.isAllowed("users-service", "127.0.0.1"))
        .thenReturn(Mono.just(accepted), Mono.just(rejected));
    var limiter = new FailClosedRedisRateLimiter(delegate);

    assertThat(limiter.isAllowed("users-service", "127.0.0.1").block()).isSameAs(accepted);
    assertThat(limiter.isAllowed("users-service", "127.0.0.1").block()).isSameAs(rejected);
    verify(delegate).setIncludeHeaders(true);
  }

  @Test
  void transformaElFailOpenDeRedisEnError() {
    var delegate = mock(RedisRateLimiter.class);
    when(delegate.getRemainingHeader()).thenReturn("X-RateLimit-Remaining");
    when(delegate.isAllowed("users-service", "127.0.0.1"))
        .thenReturn(
            Mono.just(new RateLimiter.Response(true, Map.of("X-RateLimit-Remaining", "-1"))));

    assertThatThrownBy(
            () ->
                new FailClosedRedisRateLimiter(delegate)
                    .isAllowed("users-service", "127.0.0.1")
                    .block())
        .isInstanceOf(RateLimitUnavailableException.class)
        .hasMessage("rate_limit_unavailable");
  }

  @Test
  void delegaLaConfiguracionDeRutas() {
    var delegate = mock(RedisRateLimiter.class);
    var config = new RedisRateLimiter.Config();
    when(delegate.getConfigClass()).thenReturn(RedisRateLimiter.Config.class);
    when(delegate.newConfig()).thenReturn(config);
    when(delegate.getConfig()).thenReturn(Map.of("users-service", config));
    var limiter = new FailClosedRedisRateLimiter(delegate);

    assertThat(limiter.getConfigClass()).isEqualTo(RedisRateLimiter.Config.class);
    assertThat(limiter.newConfig()).isSameAs(config);
    assertThat(limiter.getConfig()).containsEntry("users-service", config);
  }

  @Test
  void configuraLosBucketsDeAutenticacionYRegistro() throws Exception {
    var limiter = mock(RedisRateLimiter.class);
    var configurations = new HashMap<String, RedisRateLimiter.Config>();
    when(limiter.getConfig()).thenReturn(configurations);

    new RateLimitConfiguration().authBuckets(limiter).afterPropertiesSet();

    assertThat(configurations).containsKeys("auth-login", "auth-session", "users-register");
    assertThat(configurations.get("auth-login").getReplenishRate()).isEqualTo(1);
    assertThat(configurations.get("auth-login").getBurstCapacity()).isEqualTo(5);
    assertThat(configurations.get("auth-session").getReplenishRate()).isEqualTo(5);
    assertThat(configurations.get("auth-session").getBurstCapacity()).isEqualTo(10);
  }

  @Test
  void devuelveUn500ConMensajeCuandoRedisNoResponde() {
    var exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/api/v1/users/1"));

    new RateLimitErrorHandler()
        .handle(exchange, new RateLimitUnavailableException("rate_limit_unavailable"))
        .block();

    assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
    assertThat(exchange.getResponse().getBodyAsString().block())
        .isEqualTo("{\"error\":\"rate_limit_unavailable\"}");
  }

  @Test
  void noInterceptaErroresAjenos() {
    var exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/api/v1/users/1"));
    var error = new IllegalStateException("unrelated");

    assertThatThrownBy(() -> new RateLimitErrorHandler().handle(exchange, error).block())
        .isSameAs(error);
  }
}
