package com.discordia.gateway.bis;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

import com.discordia.gateway.TestJwtKeys;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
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
class BisRouteTest {
  private static final String ROOT = "/api/v1/attachments";
  private static final String ACTOR_HEADER = "X-Download-Actor";
  private static final String IAM_HEADER = "X-Serverless-Authorization";
  private static final AtomicReference<Forwarded> FORWARDED = new AtomicReference<>();
  private static final HttpServer DOWNSTREAM = startDownstream();

  @LocalServerPort private int port;
  @Autowired private JwtEncoder encoder;
  @MockitoBean private ReactiveStringRedisTemplate redis;
  @MockitoBean private BisCloudRunIdentity identity;
  private final HttpClient client = HttpClient.newHttpClient();

  @DynamicPropertySource
  static void properties(DynamicPropertyRegistry registry) {
    TestJwtKeys.register(registry);
    registry.add("BIS_SERVICE_URI", () -> "http://localhost:" + DOWNSTREAM.getAddress().getPort());
  }

  @BeforeEach
  void setUp() {
    FORWARDED.set(null);
    when(redis.hasKey(anyString())).thenReturn(Mono.just(false));
    when(identity.enabled()).thenReturn(true);
    when(identity.get()).thenReturn(Mono.just("test-google-identity"));
  }

  @AfterAll
  static void stopDownstream() {
    DOWNSTREAM.stop(0);
  }

  @Test
  void forwardsBaseAndNestedPathsWithAnyMethodAndReplacesClientIdentity() throws Exception {
    assertThat(send(request(ROOT).header("Authorization", bearer()).GET())).isEqualTo(204);

    var path = ROOT + "/new-operation/resource?variant=original";
    var result =
        send(
            request(path)
                .header("Authorization", bearer())
                .header(ACTOR_HEADER, "client-supplied-user")
                .header(IAM_HEADER, "client-supplied-identity")
                .method("PATCH", HttpRequest.BodyPublishers.noBody()));

    assertThat(result).isEqualTo(405);
    assertThat(FORWARDED.get())
        .isEqualTo(
            new Forwarded(
                "PATCH",
                path,
                "Bearer test-google-identity",
                "Bearer test-google-identity",
                "attachment-reader"));
  }

  @Test
  void keepsInternalPathsPrivateAndRequiresAValidSession() throws Exception {
    assertThat(send(request(ROOT + "/example/download").GET())).isEqualTo(401);
    assertThat(
            send(
                request("/internal/v1/message-uploads/example/download-revocation")
                    .header("Authorization", bearer())
                    .PUT(HttpRequest.BodyPublishers.noBody())))
        .isEqualTo(404);
    assertThat(FORWARDED.get()).isNull();
  }

  @Test
  void doesNotForwardWhenDisabledOrWithoutServiceIdentity() throws Exception {
    when(identity.enabled()).thenReturn(false);
    assertThat(send(request(ROOT).header("Authorization", bearer()).GET())).isEqualTo(404);
    when(identity.enabled()).thenReturn(true);
    when(identity.get()).thenReturn(Mono.empty());
    assertThat(send(request(ROOT).header("Authorization", bearer()).GET())).isEqualTo(503);
    assertThat(FORWARDED.get()).isNull();
  }

  private HttpRequest.Builder request(String path) {
    return HttpRequest.newBuilder(URI.create("http://localhost:" + port + path));
  }

  private int send(HttpRequest.Builder request) throws Exception {
    return client.send(request.build(), HttpResponse.BodyHandlers.discarding()).statusCode();
  }

  private String bearer() {
    var claims =
        JwtClaimsSet.builder()
            .issuer("https://gateway.discordia.local")
            .subject("attachment-reader")
            .expiresAt(Instant.now().plusSeconds(60))
            .claim("sid", UUID.randomUUID().toString())
            .build();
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
            try {
              var headers = exchange.getRequestHeaders();
              FORWARDED.set(
                  new Forwarded(
                      exchange.getRequestMethod(),
                      exchange.getRequestURI().toString(),
                      headers.getFirst("Authorization"),
                      headers.getFirst(IAM_HEADER),
                      headers.getFirst(ACTOR_HEADER)));
              exchange.sendResponseHeaders(
                  "PATCH".equals(exchange.getRequestMethod()) ? 405 : 204, -1);
            } finally {
              exchange.close();
            }
          });
      server.start();
      return server;
    } catch (IOException exception) {
      throw new IllegalStateException("Cannot start BIS test downstream", exception);
    }
  }

  private record Forwarded(
      String method, String uri, String authorization, String iam, String actor) {}
}
