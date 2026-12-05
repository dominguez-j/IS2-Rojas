package com.discordia.gateway;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.discordia.gateway.auth.device.LinkedDeviceSessions;
import com.discordia.gateway.notifications.NotificationsIdentityToken;
import com.discordia.gateway.ratelimit.FailClosedRedisRateLimiter;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.cloud.gateway.filter.ratelimit.RateLimiter;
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
import tools.jackson.databind.ObjectMapper;

@ExtendWith(OutputCaptureExtension.class)
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "spring.rabbitmq.listener.simple.auto-startup=false",
      "server.shutdown=immediate"
    })
class NotificationsRouteTest {
  private static final String PATH = "/api/v1/notifications/installations/" + UUID.randomUUID();
  private static final String ETAG = "\"registration-version\"";
  private static final String IAM_HEADER = "X-Serverless-Authorization";
  private static final String INSTALLATION_HEADER = "X-Discordia-Installation-Id";
  private static final AtomicReference<Forwarded> FORWARDED = new AtomicReference<>();
  private static final AtomicReference<String> FORWARDED_USER = new AtomicReference<>();
  private static final AtomicReference<String> FORWARDED_SESSION = new AtomicReference<>();
  private static final AtomicReference<String> FORWARDED_INSTALLATION = new AtomicReference<>();
  private static final UUID SESSION_ID = UUID.randomUUID();
  private static final HttpServer DOWNSTREAM = startDownstream();

  @LocalServerPort private int port;
  @Autowired private JwtEncoder encoder;
  @MockitoBean private FailClosedRedisRateLimiter rateLimiter;
  @MockitoBean private ReactiveStringRedisTemplate redis;
  @MockitoBean private NotificationsIdentityToken identity;
  @MockitoBean private LinkedDeviceSessions linkedSessions;
  private final HttpClient client = HttpClient.newHttpClient();

  @DynamicPropertySource
  static void properties(DynamicPropertyRegistry registry) {
    TestJwtKeys.register(registry);
    registry.add(
        "NOTIFICATIONS_SERVICE_URI", () -> "http://localhost:" + DOWNSTREAM.getAddress().getPort());
  }

  @BeforeEach
  void setUp() {
    FORWARDED.set(null);
    when(rateLimiter.isAllowed(anyString(), anyString()))
        .thenReturn(Mono.just(new RateLimiter.Response(true, Map.of())));
    when(redis.hasKey(anyString())).thenReturn(Mono.just(false));
    when(identity.enabled()).thenReturn(true);
    when(identity.get()).thenReturn(Mono.just("google-id-token"));
    when(linkedSessions.rejectInactive(any())).thenAnswer(call -> Mono.just(call.getArgument(0)));
  }

  @AfterAll
  static void stopDownstream() {
    DOWNSTREAM.stop(0);
  }

  @Test
  void forwardsPutAndDeleteWithSeparateIdentitiesAndVersionHeaders() throws Exception {
    var jwt = "Bearer " + token();
    var body = "{\"platform\":\"android\",\"token\":\"ExpoPushToken[fixture]\"}";
    var result =
        send(
            request(PATH + "?device=android")
                .header("Authorization", jwt)
                .header(IAM_HEADER, "Bearer supplied-by-client")
                .header("If-Match", ETAG)
                .header("Content-Type", "application/json")
                .PUT(HttpRequest.BodyPublishers.ofString(body)));

    assertThat(result.statusCode()).isEqualTo(204);
    assertThat(FORWARDED_USER.get()).isEqualTo("push-tester");
    assertThat(FORWARDED_SESSION.get()).isEqualTo(SESSION_ID.toString());
    assertThat(result.headers().firstValue("ETag")).hasValue(ETAG);
    assertThat(FORWARDED.get())
        .isEqualTo(
            new Forwarded(
                "PUT", PATH + "?device=android", null, "Bearer google-id-token", ETAG, body));

    result = send(request(PATH).header("Authorization", jwt).header("If-Match", ETAG).DELETE());
    assertThat(result.statusCode()).isEqualTo(204);
    assertThat(FORWARDED.get())
        .isEqualTo(new Forwarded("DELETE", PATH, null, "Bearer google-id-token", ETAG, ""));
  }

  @Test
  void forwardsInstallationOnlyFromTheAuthenticatedLinkedSession() throws Exception {
    var path = "/api/v1/notifications/destinations/" + UUID.randomUUID();
    String supplied = UUID.randomUUID().toString();
    assertThat(
            send(request(path)
                    .header("Authorization", "Bearer " + token())
                    .header(INSTALLATION_HEADER, supplied)
                    .GET())
                .statusCode())
        .isEqualTo(204);
    assertThat(FORWARDED_INSTALLATION.get()).isNull();

    var installation = UUID.randomUUID();
    assertThat(
            send(request(path)
                    .header("Authorization", "Bearer " + token(installation))
                    .header(INSTALLATION_HEADER, supplied)
                    .GET())
                .statusCode())
        .isEqualTo(204);
    assertThat(FORWARDED_INSTALLATION.get()).isEqualTo(installation.toString());
  }

  @Test
  void rejectsUnauthenticatedAndRevokedRequestsBeforeProxying() throws Exception {
    assertThat(send(request(PATH).DELETE()).statusCode()).isEqualTo(401);
    when(redis.hasKey(anyString())).thenReturn(Mono.just(true));
    assertThat(
            send(request(PATH).header("Authorization", "Bearer " + token()).DELETE()).statusCode())
        .isEqualTo(401);
    assertThat(FORWARDED.get()).isNull();
  }

  @Test
  void doesNotProxyWhenGoogleIdentityIsUnavailable() throws Exception {
    when(identity.get()).thenReturn(Mono.error(new IOException("identity unavailable")));
    var result = send(request(PATH).header("Authorization", "Bearer " + token()).DELETE());
    assertThat(result.statusCode()).isEqualTo(503);
    assertThat(FORWARDED.get()).isNull();
  }

  @Test
  void stripsClientSuppliedCloudRunIdentityInLocalMode() throws Exception {
    when(identity.enabled()).thenReturn(false);
    var result =
        send(
            request(PATH)
                .header("Authorization", "Bearer " + token())
                .header(IAM_HEADER, "Bearer supplied-by-client")
                .DELETE());
    assertThat(result.statusCode()).isEqualTo(204);
    assertThat(FORWARDED.get().googleIdentity()).isNull();
    verify(identity, never()).get();
  }

  @Test
  void forwardsTheNotificationsNamespaceAndLetsDownstreamDecideWhichMethodsExist()
      throws Exception {
    var jwt = "Bearer " + token();
    for (var path : List.of("/api/v1/notifications", "/api/v1/notifications/preferences/devices")) {
      assertThat(send(request(path).header("Authorization", jwt).GET()).statusCode())
          .isEqualTo(204);
      assertThat(FORWARDED.get())
          .isEqualTo(new Forwarded("GET", path, null, "Bearer google-id-token", null, ""));
    }

    assertThat(send(request(PATH).header("Authorization", jwt).GET()).statusCode()).isEqualTo(405);
    assertThat(FORWARDED.get().path()).isEqualTo(PATH);
  }

  @Test
  void doesNotExposePathsOutsideTheNotificationsNamespace() throws Exception {
    var jwt = "Bearer " + token();
    for (var path : List.of("/internal/readyz", "/api/v1/notifications-other")) {
      assertThat(send(request(path).header("Authorization", jwt).GET()).statusCode())
          .isEqualTo(404);
    }
    assertThat(FORWARDED.get()).isNull();
  }

  @Test
  void browsersCanReadAndSendInstallationVersions() throws Exception {
    var origin = "http://localhost:8081";
    var preflight =
        send(
            request(PATH)
                .header("Origin", origin)
                .header("Access-Control-Request-Method", "PUT")
                .header("Access-Control-Request-Headers", "authorization,content-type,if-match")
                .method("OPTIONS", HttpRequest.BodyPublishers.noBody()));
    assertThat(preflight.statusCode()).isEqualTo(200);
    assertThat(preflight.headers().firstValue("Access-Control-Allow-Headers"))
        .hasValueSatisfying(value -> assertThat(value).containsIgnoringCase("if-match"));

    var response =
        send(
            request(PATH)
                .header("Origin", origin)
                .header("Authorization", "Bearer " + token())
                .DELETE());
    assertThat(response.headers().firstValue("Access-Control-Expose-Headers"))
        .hasValueSatisfying(value -> assertThat(value).containsIgnoringCase("etag"));
  }

  @Test
  void emitsEcsJsonWithCloudLoggingSeverity(CapturedOutput output) {
    LoggerFactory.getLogger(NotificationsRouteTest.class)
        .atWarn()
        .addKeyValue("event.action", "notifications.logging.format_test")
        .addKeyValue("request_id", "diagnostic")
        .log("notifications-structured-format-check");
    var line =
        output
            .getAll()
            .lines()
            .filter(value -> value.contains("notifications-structured-format-check"))
            .findFirst()
            .orElseThrow();
    var event = new ObjectMapper().readTree(line);
    assertThat(event.get("severity").asText()).isEqualTo("WARNING");
    assertThat(event.get("event").get("action").asText())
        .isEqualTo("notifications.logging.format_test");
    assertThat(event.get("request_id").asText()).isEqualTo("diagnostic");
  }

  @Test
  void exposesTheNotificationsSpecAndListsItInCentralSwagger() throws Exception {
    var response = send(request("/notifications/openapi.json").GET());

    assertThat(response.statusCode()).isEqualTo(200);
    assertThat(response.body()).contains("/api/v1/notifications/installations/{installation_id}");
    assertThat(FORWARDED.get())
        .isEqualTo(new Forwarded("GET", "/openapi.json", null, "Bearer google-id-token", null, ""));

    var config = send(request("/v3/api-docs/swagger-config").GET());
    assertThat(config.statusCode()).isEqualTo(200);
    assertThat(config.body()).contains("Notifications V1", "/notifications/openapi.json");
  }

  private HttpRequest.Builder request(String path) {
    return HttpRequest.newBuilder(URI.create("http://localhost:" + port + path));
  }

  private HttpResponse<String> send(HttpRequest.Builder request) throws Exception {
    return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
  }

  private String token() {
    return token(null);
  }

  private String token(UUID installation) {
    var claims =
        JwtClaimsSet.builder()
            .issuer("https://gateway.discordia.local")
            .subject("push-tester")
            .expiresAt(Instant.now().plusSeconds(60))
            .claim("sid", SESSION_ID.toString());
    if (installation != null) {
      claims
          .claim(LinkedDeviceSessions.MODE_CLAIM, LinkedDeviceSessions.MODE)
          .claim(LinkedDeviceSessions.INSTALLATION_CLAIM, installation.toString());
    }
    return encoder
        .encode(
            JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims.build()))
        .getTokenValue();
  }

  private static HttpServer startDownstream() {
    try {
      var server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
      server.createContext(
          "/",
          exchange -> {
            var headers = exchange.getRequestHeaders();
            FORWARDED_USER.set(headers.getFirst("X-Discordia-Username"));
            FORWARDED_SESSION.set(headers.getFirst("X-Discordia-Session-Id"));
            FORWARDED_INSTALLATION.set(headers.getFirst(INSTALLATION_HEADER));
            FORWARDED.set(
                new Forwarded(
                    exchange.getRequestMethod(), exchange.getRequestURI().toString(),
                    headers.getFirst("Authorization"), headers.getFirst(IAM_HEADER),
                    headers.getFirst("If-Match"),
                        new String(
                            exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8)));
            if ("/openapi.json".equals(exchange.getRequestURI().getPath())) {
              byte[] schema =
                  ("{\"openapi\":\"3.1.0\",\"paths\":"
                          + "{\"/api/v1/notifications/installations/{installation_id}\":{}}}")
                      .getBytes(StandardCharsets.UTF_8);
              exchange.getResponseHeaders().set("Content-Type", "application/json");
              exchange.sendResponseHeaders(200, schema.length);
              try (var output = exchange.getResponseBody()) {
                output.write(schema);
              }
              return;
            }
            exchange.getResponseHeaders().set("ETag", ETAG);
            var status =
                PATH.equals(exchange.getRequestURI().getPath())
                        && "GET".equals(exchange.getRequestMethod())
                    ? 405
                    : 204;
            exchange.sendResponseHeaders(status, -1);
            exchange.close();
          });
      server.start();
      return server;
    } catch (IOException exception) {
      throw new IllegalStateException("Cannot start notifications test downstream", exception);
    }
  }

  private record Forwarded(
      String method, String path, String jwt, String googleIdentity, String version, String body) {}
}
