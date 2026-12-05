package com.discordia.user.adapter.out.http;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.discordia.user.application.exception.FilesServiceIntegrationException;
import com.discordia.user.application.port.out.ServiceIdentityTokenProvider;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class FilesServiceHttpClientTest {
  private final UUID uploadId = UUID.randomUUID();
  private final AtomicReference<String> uploadBody = new AtomicReference<>();
  private final AtomicReference<String> downloadBody = new AtomicReference<>();
  private final AtomicReference<String> thumbnailBody = new AtomicReference<>();
  private final AtomicReference<String> idempotencyKey = new AtomicReference<>();
  private final AtomicReference<String> firstIdempotencyKey = new AtomicReference<>();
  private final AtomicReference<String> authorization = new AtomicReference<>();
  private final AtomicReference<String> serverlessAuthorization = new AtomicReference<>();
  private final AtomicInteger uploadCalls = new AtomicInteger();
  private HttpServer server;
  private String base;
  private int uploadStatus = 200;
  private boolean retryUpload;

  @BeforeEach
  void start() throws IOException {
    server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
    server.createContext(
        "/internal/v1/avatar-uploads",
        exchange -> {
          int call = uploadCalls.incrementAndGet();
          uploadBody.set(
              new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
          var key = exchange.getRequestHeaders().getFirst("Idempotency-Key");
          if (firstIdempotencyKey.get() == null) firstIdempotencyKey.set(key);
          idempotencyKey.set(key);
          authorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
          serverlessAuthorization.set(
              exchange.getRequestHeaders().getFirst("X-Serverless-Authorization"));
          if (retryUpload && call == 1) {
            respond(exchange, 500, "{\"code\":\"UNAVAILABLE\"}");
            return;
          }
          if (uploadStatus != 200) {
            respond(exchange, uploadStatus, "{\"code\":\"IDEMPOTENCY_CONFLICT\"}");
            return;
          }
          respond(
              exchange,
              200,
              "{\"upload_id\":\""
                  + uploadId
                  + "\",\"method\":\"PUT\",\"url\":\"https://storage.example.test/pending/"
                  + uploadId
                  + "\",\"headers\":{\"Content-Type\":\"image/png\"},"
                  + "\"expires_at\":\"2026-10-03T12:05:00Z\","
                  + "\"object_reference\":{\"bucket\":\"pending-bucket\",\"object\":\"pending/"
                  + uploadId
                  + "\"}}");
        });
    server.createContext(
        "/internal/v1/avatar-downloads",
        exchange -> {
          downloadBody.set(
              new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
          respond(
              exchange,
              200,
              "{\"url\":\"https://storage.example.test/avatars/source?generation=123\","
                  + "\"expires_at\":\"2026-10-03T12:05:00Z\"}");
        });
    server.createContext(
        "/internal/v1/avatar-thumbnail-downloads",
        exchange -> {
          thumbnailBody.set(
              new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
          respond(
              exchange,
              200,
              "{\"url\":\"https://storage.example.test/thumbnails/source.webp?generation=456\","
                  + "\"expires_at\":\"2026-10-03T12:05:00Z\"}");
        });
    server.start();
    base = "http://localhost:" + server.getAddress().getPort();
  }

  @AfterEach
  void stop() {
    server.stop(0);
  }

  @Test
  void reservesAnUploadWithIdentityAndStableHeaders() {
    var reservation = client(2).upload("lucia", "image/png");

    assertThat(reservation.uploadId()).isEqualTo(uploadId);
    assertThat(reservation.bucket()).isEqualTo("pending-bucket");
    assertThat(reservation.object()).isEqualTo("pending/" + uploadId);
    assertThat(reservation.headers()).containsEntry("Content-Type", "image/png");
    assertThat(uploadBody.get()).contains("\"owner\":\"lucia\"", "\"content_type\":\"image/png\"");
    assertThat(authorization.get()).isEqualTo("Bearer service-token");
    assertThat(serverlessAuthorization.get()).isEqualTo("Bearer service-token");
    assertThat(idempotencyKey.get()).isNotBlank();
  }

  @Test
  void signsExactGenerationsForOriginalAndThumbnail() {
    var original = client(2).download("avatars/source", 123);
    var thumbnail = client(2).thumbnailDownload("thumbnails/source.webp", 456);

    assertThat(original.url()).contains("generation=123");
    assertThat(thumbnail.url()).contains("generation=456");
    assertThat(downloadBody.get()).contains("\"generation\":\"123\"");
    assertThat(thumbnailBody.get()).contains("\"generation\":\"456\"");
  }

  @Test
  void retriesFiveHundredsWithTheSameIdempotencyKey() {
    retryUpload = true;
    var reservation = client(2).upload("lucia", "image/png");

    assertThat(reservation.uploadId()).isEqualTo(uploadId);
    assertThat(uploadCalls).hasValue(2);
    assertThat(idempotencyKey.get()).isNotBlank().isEqualTo(firstIdempotencyKey.get());
  }

  @Test
  void preservesRejectedStatusAndCode() {
    uploadStatus = 409;
    assertThatThrownBy(() -> client(1).upload("lucia", "image/png"))
        .isInstanceOfSatisfying(
            FilesServiceIntegrationException.class,
            failure -> {
              assertThat(failure.status()).isEqualTo(409);
              assertThat(failure.code()).isEqualTo("IDEMPOTENCY_CONFLICT");
            });
  }

  private FilesServiceHttpClient client(int attempts) {
    var identity = mock(ServiceIdentityTokenProvider.class);
    when(identity.idTokenFor(any())).thenReturn("service-token");
    return new FilesServiceHttpClient(
        URI.create(base),
        URI.create(base),
        HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build(),
        JsonMapper.builder().build(),
        identity,
        Duration.ofSeconds(5),
        attempts);
  }

  private static void respond(HttpExchange exchange, int status, String body) throws IOException {
    var bytes = body.getBytes(StandardCharsets.UTF_8);
    exchange.getResponseHeaders().set("Content-Type", "application/json");
    exchange.sendResponseHeaders(status, bytes.length);
    try (var output = exchange.getResponseBody()) {
      output.write(bytes);
    }
  }
}
