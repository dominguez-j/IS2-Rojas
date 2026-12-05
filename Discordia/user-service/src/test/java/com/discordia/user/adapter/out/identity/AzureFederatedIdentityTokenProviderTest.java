package com.discordia.user.adapter.out.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.discordia.user.application.exception.ServiceIdentityUnavailableException;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class AzureFederatedIdentityTokenProviderTest {
  private static final String SERVICE_ACCOUNT = "user-service@example.iam.gserviceaccount.com";
  private final AtomicInteger identityCalls = new AtomicInteger();
  private final AtomicInteger stsCalls = new AtomicInteger();
  private final AtomicInteger iamCalls = new AtomicInteger();
  private final AtomicReference<String> identityQuery = new AtomicReference<>();
  private final AtomicReference<String> identityHeader = new AtomicReference<>();
  private final AtomicReference<String> iamAuthorization = new AtomicReference<>();
  private HttpServer server;
  private String base;

  @BeforeEach
  void start() throws IOException {
    server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
    server.createContext(
        "/identity",
        exchange -> {
          identityCalls.incrementAndGet();
          identityQuery.set(exchange.getRequestURI().getRawQuery());
          identityHeader.set(exchange.getRequestHeaders().getFirst("X-IDENTITY-HEADER"));
          respond(exchange, 200, "{\"access_token\":\"azure-token\"}");
        });
    server.createContext(
        "/sts",
        exchange -> {
          stsCalls.incrementAndGet();
          var body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
          assertThat(body).contains("\"subjectToken\":\"azure-token\"");
          respond(exchange, 200, "{\"access_token\":\"sts-token\"}");
        });
    server.createContext(
        "/iam",
        exchange -> {
          iamCalls.incrementAndGet();
          iamAuthorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
          var body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
          assertThat(body).contains("\"audience\":\"https://files.example\"");
          respond(exchange, 200, "{\"token\":\"" + jwt(Instant.now().plusSeconds(3600)) + "\"}");
        });
    server.start();
    base = "http://localhost:" + server.getAddress().getPort();
  }

  @AfterEach
  void stop() {
    server.stop(0);
  }

  @Test
  void exchangesAzureIdentityAndCachesTheIdToken() {
    var provider = provider(Duration.ofSeconds(5));

    assertThat(provider.idTokenFor(URI.create("https://files.example"))).isNotBlank();
    assertThat(provider.idTokenFor(URI.create("https://files.example"))).isNotBlank();

    assertThat(identityCalls).hasValue(1);
    assertThat(stsCalls).hasValue(1);
    assertThat(iamCalls).hasValue(1);
    assertThat(identityHeader.get()).isEqualTo("identity-secret");
    assertThat(identityQuery.get())
        .contains("api-version=2019-08-01")
        .contains("resource=api%3A%2F%2FAzureADTokenExchange")
        .contains("client_id=client-id");
    assertThat(iamAuthorization.get()).isEqualTo("Bearer sts-token");
  }

  @Test
  void reportsIdentityFailuresWithoutLeakingTheToken() throws IOException {
    server.removeContext("/identity");
    server.createContext("/identity", exchange -> respond(exchange, 500, "{}"));
    var provider = provider(Duration.ofSeconds(5));

    assertThatThrownBy(() -> provider.idTokenFor(URI.create("https://files.example")))
        .isInstanceOf(ServiceIdentityUnavailableException.class)
        .hasMessageContaining("500")
        .hasMessageNotContaining("azure-token");
  }

  private AzureFederatedIdentityTokenProvider provider(Duration timeout) {
    return new AzureFederatedIdentityTokenProvider(
        HttpClient.newBuilder().connectTimeout(timeout).build(),
        JsonMapper.builder().build(),
        URI.create(base + "/identity"),
        "identity-secret",
        "client-id",
        "api://AzureADTokenExchange",
        URI.create(base + "/sts"),
        URI.create(base + "/iam/v1"),
        "//iam.googleapis.com/projects/123/locations/global/workloadIdentityPools/pool/providers/provider",
        SERVICE_ACCOUNT,
        timeout);
  }

  private static String jwt(Instant expiration) {
    var encoder = Base64.getUrlEncoder().withoutPadding();
    var header = encoder.encodeToString("{\"alg\":\"none\"}".getBytes(StandardCharsets.UTF_8));
    var payload =
        encoder.encodeToString(
            ("{\"exp\":" + expiration.getEpochSecond() + "}").getBytes(StandardCharsets.UTF_8));
    return header + "." + payload + ".signature";
  }

  private static void respond(com.sun.net.httpserver.HttpExchange exchange, int status, String body)
      throws IOException {
    var bytes = body.getBytes(StandardCharsets.UTF_8);
    exchange.getResponseHeaders().set("Content-Type", "application/json");
    exchange.sendResponseHeaders(status, bytes.length);
    try (var output = exchange.getResponseBody()) {
      output.write(bytes);
    }
  }
}
