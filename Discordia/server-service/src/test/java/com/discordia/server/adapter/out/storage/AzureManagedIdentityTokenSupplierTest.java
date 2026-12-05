package com.discordia.server.adapter.out.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class AzureManagedIdentityTokenSupplierTest {

  private HttpServer server;

  @BeforeEach
  void setUp() throws IOException {
    server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
    server.start();
  }

  @AfterEach
  void tearDown() {
    server.stop(0);
  }

  private AzureManagedIdentityTokenSupplier supplier(String clientId) {
    return new AzureManagedIdentityTokenSupplier(
        HttpClient.newHttpClient(),
        JsonMapper.builder().build(),
        "http://localhost:" + server.getAddress().getPort() + "/msi/token",
        "secreto-del-header",
        "api://recurso-federado",
        clientId,
        Duration.ofSeconds(2));
  }

  private void respond(
      int status, String body, AtomicReference<String> query, AtomicReference<String> header) {
    server.createContext(
        "/msi/token",
        exchange -> {
          if (query != null) query.set(exchange.getRequestURI().getRawQuery());
          if (header != null) {
            header.set(exchange.getRequestHeaders().getFirst("X-IDENTITY-HEADER"));
          }
          byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
          exchange.sendResponseHeaders(status, bytes.length);
          exchange.getResponseBody().write(bytes);
          exchange.close();
        });
  }

  @Test
  void shouldRequestTheTokenOfTheAssignedIdentityForTheFederatedResource() throws IOException {
    var query = new AtomicReference<String>();
    var header = new AtomicReference<String>();
    respond(200, "{\"access_token\":\"token-de-azure\",\"expires_on\":\"1\"}", query, header);

    assertThat(supplier("client-123").getSubjectToken(null)).isEqualTo("token-de-azure");
    assertThat(query.get())
        .isEqualTo(
            "api-version=2019-08-01&resource=api%3A%2F%2Frecurso-federado&client_id=client-123");
    assertThat(header.get()).isEqualTo("secreto-del-header");
  }

  @Test
  void shouldOmitTheClientIdWhenTheIdentityIsSystemAssigned() throws IOException {
    var query = new AtomicReference<String>();
    respond(200, "{\"access_token\":\"token-de-azure\"}", query, null);

    supplier("").getSubjectToken(null);

    assertThat(query.get()).doesNotContain("client_id");
  }

  @Test
  void shouldFailWhenAzureRejectsTheRequest() {
    respond(400, "{\"error\":\"invalid_resource\"}", null, null);

    assertThatThrownBy(() -> supplier("client-123").getSubjectToken(null))
        .isInstanceOf(IOException.class)
        .hasMessageContaining("400");
  }

  @Test
  void shouldFailWhenTheResponseHasNoToken() {
    respond(200, "{\"token_type\":\"Bearer\"}", null, null);

    assertThatThrownBy(() -> supplier("client-123").getSubjectToken(null))
        .isInstanceOf(IOException.class)
        .hasMessageContaining("no access token");
  }
}
