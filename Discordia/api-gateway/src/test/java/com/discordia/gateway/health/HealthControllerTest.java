package com.discordia.gateway.health;

import static org.assertj.core.api.Assertions.assertThat;

import com.discordia.gateway.TestJwtKeys;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.cloud.gateway.config.GatewayProperties;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

@SpringBootTest(
    webEnvironment = WebEnvironment.RANDOM_PORT,
    properties = {
      "REDIS_URL=rediss://sample:sample@redis.invalid:6380",
      "spring.rabbitmq.listener.simple.auto-startup=false",
      "server.shutdown=immediate"
    })
class HealthControllerTest {

  @DynamicPropertySource
  static void jwtKeys(DynamicPropertyRegistry registry) {
    TestJwtKeys.register(registry);
  }

  @LocalServerPort private int port;

  @Autowired private GatewayProperties gatewayProperties;

  private final HttpClient httpClient = HttpClient.newHttpClient();

  @Test
  void livezRespondeSinDependerDeLaBase() throws IOException, InterruptedException {
    var response = get("/livez");
    assertThat(response.statusCode()).isEqualTo(200);
  }

  @Test
  void readyzRespondeOkCuandoLaBaseEstaDisponible() throws IOException, InterruptedException {
    var response = get("/readyz");
    assertThat(response.statusCode()).isEqualTo(200);
  }

  @Test
  void rutasProxyRequierenAutenticacion() throws IOException, InterruptedException {
    assertThat(get("/api/v1/users/1").statusCode()).isEqualTo(401);
    assertThat(get("/api/v1/servers/1").statusCode()).isEqualTo(401);
  }

  @Test
  void swaggerV1EsPublicoYDocumentaAuthSinHealth() throws IOException, InterruptedException {
    var response = get("/v3/api-docs/v1");
    assertThat(response.statusCode()).isEqualTo(200);
    var document = new tools.jackson.databind.ObjectMapper().readTree(response.body());
    assertThat(document.path("paths").has("/api/v1/auth/login")).isTrue();
    assertThat(document.path("paths").has("/api/v1/auth/google")).isTrue();
    assertThat(document.path("paths").has("/livez")).isFalse();
    assertThat(document.path("paths").has("/readyz")).isFalse();
  }

  @Test
  void swaggerUiConfigUsaDocumentosVersionados() throws IOException, InterruptedException {
    var response = get("/v3/api-docs/swagger-config");
    assertThat(response.statusCode()).isEqualTo(200);
    assertThat(response.body())
        .contains(
            "/users/v3/api-docs/v1",
            "/servers/v3/api-docs/v1",
            "/messaging/openapi.json",
            "/v3/api-docs/v1");
    assertThat(get("/swagger-ui/index.html").statusCode()).isEqualTo(200);
  }

  @Test
  void lasRutasConfiguranLaCuotaSegunElTipoDeOperacion() {
    var expectedLimits =
        Map.of(
            "users-read", Map.entry("20", "30"),
            "users-write", Map.entry("5", "10"),
            "servers-read", Map.entry("20", "30"),
            "servers-write", Map.entry("5", "10"),
            "server-invitations-write", Map.entry("2", "5"));

    for (var expected : expectedLimits.entrySet()) {
      var route =
          gatewayProperties.getRoutes().stream()
              .filter(candidate -> expected.getKey().equals(candidate.getId()))
              .findFirst()
              .orElseThrow();
      var filter =
          route.getFilters().stream()
              .filter(candidate -> "RequestRateLimiter".equals(candidate.getName()))
              .findFirst()
              .orElseThrow();

      assertThat(filter.getArgs())
          .containsEntry("redis-rate-limiter.replenishRate", expected.getValue().getKey())
          .containsEntry("redis-rate-limiter.burstCapacity", expected.getValue().getValue())
          .containsEntry("redis-rate-limiter.requestedTokens", "1");
    }
  }

  private HttpResponse<String> get(String path) throws IOException, InterruptedException {
    var request =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).GET().build();
    return httpClient.send(request, HttpResponse.BodyHandlers.ofString());
  }
}
