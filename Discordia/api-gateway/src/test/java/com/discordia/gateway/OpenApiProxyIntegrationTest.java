package com.discordia.gateway;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

import com.discordia.gateway.ratelimit.FailClosedRedisRateLimiter;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Map;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.cloud.gateway.filter.ratelimit.RateLimiter;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import reactor.core.publisher.Mono;

@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "spring.rabbitmq.listener.simple.auto-startup=false",
      "server.shutdown=immediate"
    })
class OpenApiProxyIntegrationTest {
  private static final HttpServer DOWNSTREAM = startDownstream();
  @LocalServerPort private int port;
  @MockitoBean private FailClosedRedisRateLimiter rateLimiter;
  @MockitoBean private ReactiveStringRedisTemplate redis;
  private final HttpClient client = HttpClient.newHttpClient();

  @DynamicPropertySource
  static void properties(DynamicPropertyRegistry registry) {
    TestJwtKeys.register(registry);
    registry.add(
        "USERS_SERVICE_URI", () -> "http://localhost:" + DOWNSTREAM.getAddress().getPort());
    registry.add(
        "SERVERS_SERVICE_URI", () -> "http://localhost:" + DOWNSTREAM.getAddress().getPort());
    registry.add(
        "MESSAGING_SERVICE_URI", () -> "http://localhost:" + DOWNSTREAM.getAddress().getPort());
  }

  @BeforeEach
  void setUp() {
    when(rateLimiter.isAllowed(anyString(), anyString()))
        .thenReturn(Mono.just(new RateLimiter.Response(true, Map.of())));
    when(redis.hasKey(anyString())).thenReturn(Mono.just(false));
  }

  @AfterAll
  static void stopDownstream() {
    DOWNSTREAM.stop(0);
  }

  @Test
  void shouldProxyBothV1DocumentsWithoutAuthentication() throws Exception {
    for (String service : new String[] {"users", "servers"}) {
      var response = send(HttpRequest.newBuilder(url("/" + service + "/v3/api-docs/v1")).GET());
      assertThat(response.statusCode()).isEqualTo(200);
      assertThat(response.body()).isEqualTo("{\"seenPath\":\"/v3/api-docs/v1\"}");
    }
  }

  @Test
  void shouldProxyTheMessagingDocumentWithoutAuthentication() throws Exception {
    var response = send(HttpRequest.newBuilder(url("/messaging/openapi.json")).GET());

    assertThat(response.statusCode()).isEqualTo(200);
    assertThat(response.body()).isEqualTo("{\"seenPath\":\"/openapi.json\"}");
  }

  @Test
  void shouldForwardServerPathWithoutDuplicatingVersion() throws Exception {
    var response =
        send(
            HttpRequest.newBuilder(url("/api/v1/servers/example"))
                .header("Authorization", bearer())
                .GET());
    assertThat(response.statusCode()).isEqualTo(200);
    assertThat(response.body()).isEqualTo("{\"seenPath\":\"/api/v1/servers/example\"}");
  }

  @Test
  void shouldKeepRegistrationAndRecoveryPublicAtTheirVersionedPaths() throws Exception {
    for (String path :
        new String[] {
          "/api/v1/users/",
          "/api/v1/users/password-recovery-requests",
          "/api/v1/users/password-resets"
        }) {
      var response =
          send(HttpRequest.newBuilder(url(path)).POST(HttpRequest.BodyPublishers.ofString("{}")));
      assertThat(response.statusCode()).isEqualTo(200);
      assertThat(response.body()).isEqualTo("{\"seenPath\":\"" + path + "\"}");
    }
  }

  private URI url(String path) {
    return URI.create("http://localhost:" + port + path);
  }

  private HttpResponse<String> send(HttpRequest.Builder builder) throws Exception {
    return client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
  }

  private String bearer() {
    Instant now = Instant.now();
    var claims =
        JwtClaimsSet.builder()
            .issuer("https://gateway.discordia.local")
            .subject("mateo")
            .issuedAt(now)
            .expiresAt(now.plusSeconds(60))
            .claim("sid", "123e4567-e89b-12d3-a456-426614174001")
            .build();
    var encoder =
        new NimbusJwtEncoder(
            new ImmutableSecret<>(
                new SecretKeySpec(
                    TestJwtKeys.JWT_SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256")));
    return "Bearer "
        + encoder
            .encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
            .getTokenValue();
  }

  private static HttpServer startDownstream() {
    try {
      var server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
      server.createContext(
          "/",
          exchange -> {
            exchange.getRequestBody().readAllBytes();
            byte[] body =
                ("{\"seenPath\":\"" + exchange.getRequestURI().getPath() + "\"}")
                    .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            try (var output = exchange.getResponseBody()) {
              output.write(body);
            }
          });
      server.start();
      return server;
    } catch (IOException exception) {
      throw new IllegalStateException("Cannot start test downstream", exception);
    }
  }
}
