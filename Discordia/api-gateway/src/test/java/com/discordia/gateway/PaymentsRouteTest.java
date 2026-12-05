package com.discordia.gateway;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

import com.discordia.gateway.ratelimit.FailClosedRedisRateLimiter;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.cloud.gateway.filter.ratelimit.RateLimiter;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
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
class PaymentsRouteTest {
  private static final HttpServer DOWNSTREAM = startDownstream();
  private static final String WEBHOOK_PATH =
      "/api/v1/points/webhooks/mercadopago?data.id=123&type=payment";

  @LocalServerPort private int port;
  @MockitoBean private FailClosedRedisRateLimiter rateLimiter;
  @MockitoBean private ReactiveStringRedisTemplate redis;
  private final HttpClient client = HttpClient.newHttpClient();

  @DynamicPropertySource
  static void properties(DynamicPropertyRegistry registry) {
    TestJwtKeys.register(registry);
    registry.add(
        "PAYMENTS_SERVICE_URI", () -> "http://localhost:" + DOWNSTREAM.getAddress().getPort());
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
  void theMercadoPagoWebhookReachesPaymentsWithoutToken() throws Exception {
    var response =
        send(
            HttpRequest.newBuilder(url(WEBHOOK_PATH))
                .header("x-signature", "ts=1,v1=abc")
                .POST(HttpRequest.BodyPublishers.ofString("{}")));

    assertThat(response.statusCode()).isEqualTo(200);
    assertThat(response.body())
        .isEqualTo(
            "{\"seenPath\":\"/api/v1/points/webhooks/mercadopago?data.id=123&type=payment\"}");
  }

  @Test
  void pointsEndpointsRequireAToken() throws Exception {
    var balance = send(HttpRequest.newBuilder(url("/api/v1/points/balance")).GET());
    var purchase =
        send(
            HttpRequest.newBuilder(url("/api/v1/points/purchases"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{\"packageId\":\"points-100\"}")));

    assertThat(balance.statusCode()).isEqualTo(401);
    assertThat(purchase.statusCode()).isEqualTo(401);
  }

  @Test
  void onlyPostOnTheWebhookPathIsPublic() throws Exception {
    var response = send(HttpRequest.newBuilder(url("/api/v1/points/webhooks/mercadopago")).GET());

    assertThat(response.statusCode()).isEqualTo(401);
  }

  @Test
  void thePaymentsDocumentIsPublic() throws Exception {
    var response = send(HttpRequest.newBuilder(url("/payments/openapi.json")).GET());

    assertThat(response.statusCode()).isEqualTo(200);
    assertThat(response.body()).isEqualTo("{\"seenPath\":\"/openapi.json\"}");
  }

  @Test
  void browsersMaySendTheIdempotencyKeyHeader() throws Exception {
    var response =
        send(
            HttpRequest.newBuilder(url("/api/v1/points/purchases"))
                .header("Origin", "http://localhost:8081")
                .header("Access-Control-Request-Method", "POST")
                .header(
                    "Access-Control-Request-Headers", "authorization,content-type,idempotency-key")
                .method("OPTIONS", HttpRequest.BodyPublishers.noBody()));

    assertThat(response.statusCode()).isEqualTo(200);
    assertThat(response.headers().firstValue("Access-Control-Allow-Headers"))
        .hasValueSatisfying(headers -> assertThat(headers).containsIgnoringCase("idempotency-key"));
  }

  private URI url(String path) {
    return URI.create("http://localhost:" + port + path);
  }

  private HttpResponse<String> send(HttpRequest.Builder builder) throws Exception {
    return client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
  }

  private static HttpServer startDownstream() {
    try {
      var server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
      server.createContext(
          "/",
          exchange -> {
            exchange.getRequestBody().readAllBytes();
            var uri = exchange.getRequestURI();
            var seen = uri.getPath() + (uri.getRawQuery() == null ? "" : "?" + uri.getRawQuery());
            byte[] body = ("{\"seenPath\":\"" + seen + "\"}").getBytes(StandardCharsets.UTF_8);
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
