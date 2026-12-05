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
class VoiceRouteTest {
  private static final HttpServer DOWNSTREAM = startDownstream();
  private static final String WEBHOOK_PATH = "/api/v1/voice/livekit/webhook";

  @LocalServerPort private int port;
  @MockitoBean private FailClosedRedisRateLimiter rateLimiter;
  @MockitoBean private ReactiveStringRedisTemplate redis;
  private final HttpClient client = HttpClient.newHttpClient();

  @DynamicPropertySource
  static void properties(DynamicPropertyRegistry registry) {
    TestJwtKeys.register(registry);
    registry.add(
        "VOICE_SERVICE_URI", () -> "http://localhost:" + DOWNSTREAM.getAddress().getPort());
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
  void theLiveKitWebhookReachesVoiceWithItsSignatureAndWithoutAUserToken() throws Exception {
    // LiveKit manda su JWT firmado tal cual en Authorization, sin el prefijo Bearer.
    var response =
        send(
            HttpRequest.newBuilder(url(WEBHOOK_PATH))
                .header("Content-Type", "application/webhook+json")
                .header("Authorization", "livekit.signed.jwt")
                .POST(HttpRequest.BodyPublishers.ofString("{\"event\":\"participant_joined\"}")));

    assertThat(response.statusCode()).isEqualTo(200);
    assertThat(response.body())
        .isEqualTo(
            "{\"seenPath\":\"/api/v1/voice/livekit/webhook\",\"auth\":\"livekit.signed.jwt\"}");
  }

  @Test
  void onlyPostOnTheWebhookPathIsPublic() throws Exception {
    var response = send(HttpRequest.newBuilder(url(WEBHOOK_PATH)).GET());

    assertThat(response.statusCode()).isEqualTo(401);
  }

  @Test
  void theRestOfTheVoiceApiRequiresAToken() throws Exception {
    var participants =
        send(HttpRequest.newBuilder(url("/api/v1/voice/servers/abc/participants")).GET());
    var call =
        send(
            HttpRequest.newBuilder(url("/api/v1/voice/calls"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{}")));

    assertThat(participants.statusCode()).isEqualTo(401);
    assertThat(call.statusCode()).isEqualTo(401);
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
            var auth = exchange.getRequestHeaders().getFirst("Authorization");
            byte[] body =
                ("{\"seenPath\":\""
                        + exchange.getRequestURI().getPath()
                        + "\",\"auth\":\""
                        + auth
                        + "\"}")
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
