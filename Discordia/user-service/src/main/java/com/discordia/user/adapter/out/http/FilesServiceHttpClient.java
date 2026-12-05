package com.discordia.user.adapter.out.http;

import com.discordia.user.application.exception.FilesServiceIntegrationException;
import com.discordia.user.application.exception.ServiceIdentityUnavailableException;
import com.discordia.user.application.port.out.ServiceIdentityTokenProvider;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** Cliente HTTP interno de Files Service para reservar y firmar URLs de avatar. */
@RequiredArgsConstructor
public final class FilesServiceHttpClient {
  private static final String UPLOADS = "/internal/v1/avatar-uploads";
  private static final String DOWNLOADS = "/internal/v1/avatar-downloads";
  private static final String THUMBNAIL_DOWNLOADS = "/internal/v1/avatar-thumbnail-downloads";

  private final URI baseUri;
  private final URI audience;
  private final HttpClient http;
  private final ObjectMapper json;
  private final ServiceIdentityTokenProvider identity;
  private final Duration requestTimeout;
  private final int maxAttempts;

  public UploadReservation upload(String owner, String contentType) {
    Map<String, Object> body = new LinkedHashMap<>();
    body.put("owner", owner);
    body.put("content_type", contentType);
    try {
      var response = send(UPLOADS, body, UUID.randomUUID());
      var reference = requiredNode(response, "object_reference");
      return new UploadReservation(
          UUID.fromString(requiredText(response, "upload_id")),
          requiredText(response, "url"),
          headers(requiredNode(response, "headers")),
          Instant.parse(requiredText(response, "expires_at")),
          requiredText(reference, "bucket"),
          requiredText(reference, "object"));
    } catch (FilesServiceIntegrationException failure) {
      throw failure;
    } catch (RuntimeException failure) {
      throw new FilesServiceIntegrationException(502, "INVALID_RESPONSE", failure);
    }
  }

  public DownloadGrant download(String object, long generation) {
    return download(DOWNLOADS, object, generation);
  }

  public DownloadGrant thumbnailDownload(String object, long generation) {
    return download(THUMBNAIL_DOWNLOADS, object, generation);
  }

  private DownloadGrant download(String path, String object, long generation) {
    Map<String, Object> body = new LinkedHashMap<>();
    body.put("object", object);
    body.put("generation", Long.toString(generation));
    try {
      var response = send(path, body, null);
      return new DownloadGrant(
          requiredText(response, "url"), Instant.parse(requiredText(response, "expires_at")));
    } catch (FilesServiceIntegrationException failure) {
      throw failure;
    } catch (RuntimeException failure) {
      throw new FilesServiceIntegrationException(502, "INVALID_RESPONSE", failure);
    }
  }

  private JsonNode send(String path, Map<String, Object> body, UUID idempotencyKey) {
    var requestBody = write(body);
    for (int attempt = 1; attempt <= maxAttempts; attempt++) {
      try {
        var token = identity.idTokenFor(audience);
        var request =
            HttpRequest.newBuilder(endpoint(path))
                .timeout(requestTimeout)
                .header("Authorization", "Bearer " + token)
                .header("X-Serverless-Authorization", "Bearer " + token)
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(requestBody));
        if (idempotencyKey != null) {
          request.header("Idempotency-Key", idempotencyKey.toString());
        }
        var response = http.send(request.build(), HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() >= 200 && response.statusCode() < 300) {
          return json.readTree(response.body());
        }
        if (response.statusCode() >= 500 && attempt < maxAttempts) continue;
        throw new FilesServiceIntegrationException(
            response.statusCode(), errorCode(response.body()));
      } catch (ServiceIdentityUnavailableException failure) {
        if (attempt < maxAttempts) continue;
        throw new FilesServiceIntegrationException(503, "IDENTITY_UNAVAILABLE", failure);
      } catch (IOException failure) {
        if (attempt < maxAttempts) continue;
        throw new FilesServiceIntegrationException(503, "UNAVAILABLE", failure);
      } catch (InterruptedException failure) {
        Thread.currentThread().interrupt();
        throw new FilesServiceIntegrationException(503, "INTERRUPTED", failure);
      } catch (RuntimeException failure) {
        if (failure instanceof FilesServiceIntegrationException integration) throw integration;
        throw new FilesServiceIntegrationException(502, "INVALID_RESPONSE", failure);
      }
    }
    throw new FilesServiceIntegrationException(503, "UNAVAILABLE");
  }

  private URI endpoint(String path) {
    var base = baseUri.toString();
    return URI.create((base.endsWith("/") ? base.substring(0, base.length() - 1) : base) + path);
  }

  private String write(Map<String, Object> body) {
    try {
      return json.writeValueAsString(body);
    } catch (RuntimeException failure) {
      throw new FilesServiceIntegrationException(502, "INVALID_REQUEST", failure);
    }
  }

  private String errorCode(String body) {
    try {
      var code = json.readTree(body).path("code").asString("");
      return code.isBlank() ? "HTTP_ERROR" : code;
    } catch (RuntimeException ignored) {
      return "HTTP_ERROR";
    }
  }

  private static Map<String, String> headers(JsonNode node) {
    var headers = new LinkedHashMap<String, String>();
    node.properties().forEach(entry -> headers.put(entry.getKey(), entry.getValue().asString("")));
    return Map.copyOf(headers);
  }

  private static String requiredText(JsonNode node, String field) {
    var value = node.path(field).asString("");
    if (value.isBlank()) throw new FilesServiceIntegrationException(502, "INVALID_RESPONSE");
    return value;
  }

  private static JsonNode requiredNode(JsonNode node, String field) {
    var value = node.get(field);
    if (value == null || value.isNull()) {
      throw new FilesServiceIntegrationException(502, "INVALID_RESPONSE");
    }
    return value;
  }

  public record UploadReservation(
      UUID uploadId,
      String url,
      Map<String, String> headers,
      Instant expiresAt,
      String bucket,
      String object) {}

  public record DownloadGrant(String url, Instant expiresAt) {}
}
