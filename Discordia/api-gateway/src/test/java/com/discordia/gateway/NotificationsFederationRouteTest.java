package com.discordia.gateway;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.cloud.gateway.filter.RouteToRequestUrlFilter.ROUTE_TO_URL_FILTER_ORDER;
import static org.springframework.cloud.gateway.support.ServerWebExchangeUtils.GATEWAY_REQUEST_URL_ATTR;

import com.discordia.gateway.ratelimit.FailClosedRedisRateLimiter;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.cloud.gateway.filter.ratelimit.RateLimiter;
import org.springframework.context.annotation.Bean;
import org.springframework.core.Ordered;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.convention.TestBean;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.reactive.function.client.ClientRequest;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;
import tools.jackson.databind.ObjectMapper;

@ExtendWith(OutputCaptureExtension.class)
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "spring.rabbitmq.listener.simple.auto-startup=false",
      "server.shutdown=immediate",
      "NOTIFICATIONS_CLOUD_RUN_IAM_ENABLED=true",
      "NOTIFICATIONS_CLOUD_RUN_IDENTITY_PROVIDER=azure-federation"
    })
class NotificationsFederationRouteTest {
  private static final String NS = "https://notifications.example";
  private static final String STS = "https://sts.googleapis.com/v1/token";
  private static final String ACCOUNT = "gateway@fixture.iam.gserviceaccount.com";
  private static final String IAM =
      "https://iamcredentials.googleapis.com/v1/projects/-/serviceAccounts/"
          + ACCOUNT
          + ":generateIdToken";
  private static final String POOL =
      "projects/123/locations/global/workloadIdentityPools/pool/providers/azure";
  private static final String CLIENT_ID = "b415c932-fdba-4480-ac78-177717edd0bc";
  private static final String RESOURCE = "api://federation-fixture";
  private static final String HEADER = "synthetic-azure-header";
  private static final String ENTRA_TOKEN = "synthetic-entra-token";
  private static final String STS_TOKEN = "synthetic-sts-token";
  private static final String PRIVATE_DIAGNOSTIC = "synthetic-upstream-private-error";
  private static final String IAM_HEADER = "X-Serverless-Authorization";
  private static final String PATH = "/api/v1/notifications/installations/" + UUID.randomUUID();
  private static final String ETAG = "\"fixture-version\"";
  private static final List<Call> CALLS = new CopyOnWriteArrayList<>();
  private static final AtomicReference<Fixture> FIXTURE = new AtomicReference<>();
  private static final HttpServer SERVER = server();

  @LocalServerPort private int port;
  @Autowired private JwtEncoder encoder;
  @MockitoBean private FailClosedRedisRateLimiter rateLimiter;
  @MockitoBean private ReactiveStringRedisTemplate redis;
  @TestBean private WebClient federationWebClient;
  private final HttpClient client = HttpClient.newHttpClient();
  private final ObjectMapper json = new ObjectMapper();

  @DynamicPropertySource
  static void properties(DynamicPropertyRegistry registry) {
    TestJwtKeys.register(registry);
    registry.add("NOTIFICATIONS_SERVICE_URI", () -> NS);
    registry.add("IDENTITY_ENDPOINT", () -> localOrigin() + "/identity");
    registry.add("IDENTITY_HEADER", () -> HEADER);
    registry.add("AZURE_FEDERATION_MANAGED_IDENTITY_CLIENT_ID", () -> CLIENT_ID);
    registry.add("AZURE_FEDERATION_TOKEN_RESOURCE", () -> RESOURCE);
    registry.add("GOOGLE_FEDERATION_PROVIDER_RESOURCE", () -> POOL);
    registry.add("GOOGLE_FEDERATION_SERVICE_ACCOUNT", () -> ACCOUNT);
    registry.add("MESSAGING_SERVICE_URI", NotificationsFederationRouteTest::localOrigin);
  }

  @AfterAll
  static void stopServer() {
    SERVER.stop(0);
  }

  @Test
  void preservesTheNotificationsContractWithFederatedIdentity(CapturedOutput output)
      throws Exception {
    when(rateLimiter.isAllowed(anyString(), anyString()))
        .thenReturn(Mono.just(new RateLimiter.Response(true, Map.of())));
    when(redis.hasKey(anyString())).thenReturn(Mono.just(false));
    var jwt = "Bearer " + userToken();
    var goodToken = idToken(NS, Instant.now().plusSeconds(600));

    assertFailure(new Fixture(0, 200, 200, goodToken), jwt, "SOURCE_IDENTITY", 0, output);
    assertFailure(new Fixture(403, 200, 200, goodToken), jwt, "SOURCE_IDENTITY", 1, output);
    assertFailure(new Fixture(200, 500, 200, goodToken), jwt, "TOKEN_EXCHANGE", 2, output);
    assertFailure(new Fixture(200, 200, 403, goodToken), jwt, "TARGET_IDENTITY", 3, output);
    assertFailure(new Fixture(200, 200, 200, null), jwt, "TARGET_IDENTITY", 3, output);
    assertFailure(
        new Fixture(200, 200, 200, idToken(NS, Instant.now().minusSeconds(1))),
        jwt,
        "TARGET_IDENTITY",
        3,
        output);
    assertFailure(
        new Fixture(
            200, 200, 200, idToken("https://wrong.example", Instant.now().plusSeconds(600))),
        jwt,
        "TARGET_IDENTITY",
        3,
        output);

    CALLS.clear();
    FIXTURE.set(new Fixture(200, 200, 200, goodToken));
    assertThat(send(PATH, null).statusCode()).isEqualTo(401);
    assertThat(CALLS).isEmpty();

    var result = send(PATH + "?device=android", jwt);
    assertThat(result.statusCode()).isEqualTo(204);
    assertThat(result.headers().firstValue("ETag")).hasValue(ETAG);
    assertThat(CALLS).hasSize(4);
    assertExchange();
    assertThat(CALLS.get(3))
        .isEqualTo(
            new Call(
                "PUT", PATH + "?device=android", null, null, "Bearer " + goodToken, ETAG, "{}"));

    assertThat(send("/notifications/openapi.json", null).statusCode()).isEqualTo(200);
    assertThat(CALLS).hasSize(5);
    assertThat(CALLS.get(4))
        .isEqualTo(new Call("GET", "/openapi.json", null, null, "Bearer " + goodToken, null, ""));

    assertThat(send("/api/v1/notifications/forbidden", jwt).statusCode()).isEqualTo(403);
    assertThat(CALLS).hasSize(6);
    assertThat(send("/api/v1/conversations", jwt).statusCode()).isEqualTo(204);
    assertThat(CALLS.get(6).path()).isEqualTo("/api/v1/conversations");
    assertThat(CALLS.get(6).serverlessAuthorization()).isNull();

    when(redis.hasKey(anyString())).thenReturn(Mono.just(true));
    assertThat(send(PATH, jwt).statusCode()).isEqualTo(401);
    assertThat(CALLS).hasSize(7);
    assertThat(output.getAll())
        .doesNotContain(HEADER, ENTRA_TOKEN, STS_TOKEN, goodToken, PRIVATE_DIAGNOSTIC);
  }

  private void assertFailure(
      Fixture fixture, String jwt, String stage, int calls, CapturedOutput output)
      throws Exception {
    CALLS.clear();
    FIXTURE.set(fixture);
    int logStart = output.getAll().length();
    var result = send(PATH, jwt);
    assertThat(result.statusCode()).isEqualTo(503);
    assertThat(result.body()).doesNotContain(PRIVATE_DIAGNOSTIC, ENTRA_TOKEN, STS_TOKEN, HEADER);
    assertThat(CALLS).hasSize(calls);
    var entry =
        output
            .getAll()
            .substring(logStart)
            .lines()
            .filter(line -> line.contains("notifications.proxy.identity_unavailable"))
            .findFirst()
            .orElseThrow();
    assertThat(entry).contains("request_id", stage);
  }

  private void assertExchange() {
    var azure = CALLS.get(0);
    assertThat(azure.method()).isEqualTo("GET");
    assertThat(URI.create(azure.path()).getQuery())
        .isEqualTo("api-version=2019-08-01&resource=" + RESOURCE + "&client_id=" + CLIENT_ID);
    assertThat(azure.identityHeader()).isEqualTo(HEADER);
    assertThat(azure.authorization()).isNull();

    var sts = CALLS.get(1);
    assertThat(sts.method()).isEqualTo("POST");
    assertThat(sts.path()).isEqualTo(URI.create(STS).getPath());
    assertThat(sts.identityHeader()).isNull();
    assertThat(sts.authorization()).isNull();
    assertThat(json.readTree(sts.body()))
        .isEqualTo(
            json.valueToTree(
                Map.of(
                    "audience", "//iam.googleapis.com/" + POOL,
                    "grantType", "urn:ietf:params:oauth:grant-type:token-exchange",
                    "requestedTokenType", "urn:ietf:params:oauth:token-type:access_token",
                    "scope", "https://www.googleapis.com/auth/cloud-platform",
                    "subjectTokenType", "urn:ietf:params:oauth:token-type:jwt",
                    "subjectToken", ENTRA_TOKEN)));

    var iam = CALLS.get(2);
    assertThat(iam.method()).isEqualTo("POST");
    assertThat(iam.path()).isEqualTo(URI.create(IAM).getPath());
    assertThat(iam.identityHeader()).isNull();
    assertThat(iam.authorization()).isEqualTo("Bearer " + STS_TOKEN);
    assertThat(json.readTree(iam.body()))
        .isEqualTo(json.valueToTree(Map.of("audience", NS, "includeEmail", true)));
  }

  private HttpResponse<String> send(String path, String jwt) throws Exception {
    var request =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .timeout(Duration.ofSeconds(12));
    if (jwt != null) {
      request.header("Authorization", jwt);
    }
    if (path.startsWith(PATH)) {
      request
          .header(IAM_HEADER, "Bearer ignored-client-token")
          .header("If-Match", ETAG)
          .header("Content-Type", "application/json")
          .PUT(HttpRequest.BodyPublishers.ofString("{}"));
    }
    return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
  }

  private String userToken() {
    var claims =
        JwtClaimsSet.builder()
            .issuer("https://gateway.discordia.local")
            .subject("push-tester")
            .expiresAt(Instant.now().plusSeconds(120))
            .claim("sid", UUID.randomUUID().toString())
            .build();
    return encoder
        .encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
        .getTokenValue();
  }

  private static String idToken(String audience, Instant expiration) throws Exception {
    var claims =
        new JWTClaimsSet.Builder().audience(audience).expirationTime(Date.from(expiration)).build();
    var jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims);
    jwt.sign(new MACSigner(new byte[32]));
    return jwt.serialize();
  }

  private static String localOrigin() {
    return "http://localhost:" + SERVER.getAddress().getPort();
  }

  private static HttpServer server() {
    try {
      var server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
      server.createContext("/", NotificationsFederationRouteTest::handle);
      server.start();
      return server;
    } catch (IOException exception) {
      throw new IllegalStateException("Cannot start federation fixtures", exception);
    }
  }

  private static void handle(HttpExchange exchange) throws IOException {
    try (exchange) {
      var headers = exchange.getRequestHeaders();
      CALLS.add(
          new Call(
              exchange.getRequestMethod(),
              exchange.getRequestURI().toString(),
              headers.getFirst("Authorization"),
              headers.getFirst("X-IDENTITY-HEADER"),
              headers.getFirst(IAM_HEADER),
              headers.getFirst("If-Match"),
              new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8)));
      var fixture = FIXTURE.get();
      var path = exchange.getRequestURI().getPath();
      switch (path) {
        case "/identity" -> reply(exchange, fixture.azureStatus(), accessToken(ENTRA_TOKEN));
        case "/v1/token" -> reply(exchange, fixture.stsStatus(), accessToken(STS_TOKEN));
        case "/openapi.json" -> reply(exchange, 200, "{\"openapi\":\"3.1.0\"}");
        case "/api/v1/notifications/forbidden" -> reply(exchange, 403, "{}");
        default -> {
          if (path.equals(URI.create(IAM).getPath())) {
            var token = fixture.idToken();
            reply(
                exchange,
                fixture.iamStatus(),
                token == null ? "{}" : "{\"token\":\"" + token + "\"}");
          } else {
            exchange.getResponseHeaders().set("ETag", ETAG);
            exchange.sendResponseHeaders(204, -1);
          }
        }
      }
    }
  }

  private static String accessToken(String token) {
    return "{\"access_token\":\"" + token + "\"}";
  }

  private static void reply(HttpExchange exchange, int status, String body) throws IOException {
    exchange.getResponseHeaders().set("Content-Type", "application/json");
    var bytes =
        (status >= 400 ? "{\"error\":\"" + PRIVATE_DIAGNOSTIC + "\"}" : body)
            .getBytes(StandardCharsets.UTF_8);
    exchange.sendResponseHeaders(status, bytes.length);
    exchange.getResponseBody().write(bytes);
  }

  static WebClient federationWebClient() {
    return WebClient.builder()
        .filter(
            (request, next) -> {
              if (List.of(STS, IAM).contains(request.url().toString())) {
                var localUrl = URI.create(localOrigin() + request.url().getRawPath());
                return next.exchange(ClientRequest.from(request).url(localUrl).build());
              }
              var url = request.url();
              if (URI.create(localOrigin()).getAuthority().equals(url.getAuthority())
                  && "/identity".equals(url.getPath())) {
                return FIXTURE.get().azureStatus() == 0 ? Mono.never() : next.exchange(request);
              }
              return Mono.error(new AssertionError("Unexpected identity request in the test"));
            })
        .build();
  }

  @TestConfiguration(proxyBeanMethods = false)
  static class LocalTransports {
    @Bean
    GlobalFilter notificationsTestTransport() {
      return new LocalNotificationsTransport();
    }
  }

  private static final class LocalNotificationsTransport implements GlobalFilter, Ordered {
    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
      URI upstream = exchange.getRequiredAttribute(GATEWAY_REQUEST_URL_ATTR);
      if (URI.create(NS).getHost().equals(upstream.getHost())) {
        var query = upstream.getRawQuery();
        var path = upstream.getRawPath() + (query == null ? "" : "?" + query);
        exchange.getAttributes().put(GATEWAY_REQUEST_URL_ATTR, URI.create(localOrigin() + path));
      }
      return chain.filter(exchange);
    }

    @Override
    public int getOrder() {
      return ROUTE_TO_URL_FILTER_ORDER + 1;
    }
  }

  private record Fixture(int azureStatus, int stsStatus, int iamStatus, String idToken) {}

  private record Call(
      String method,
      String path,
      String authorization,
      String identityHeader,
      String serverlessAuthorization,
      String ifMatch,
      String body) {}
}
