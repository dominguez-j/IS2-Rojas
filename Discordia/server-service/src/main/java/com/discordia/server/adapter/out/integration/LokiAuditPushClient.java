package com.discordia.server.adapter.out.integration;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

/**
 * Manda los eventos de auditoría directo a Loki con su API de push. En GCP los lleva Alloy desde
 * Cloud Logging, pero en Azure los logs de la container app van a Log Analytics y nadie los llevaba
 * a Loki: el registro de auditoría quedaba vacío. Se activa con {@code LOKI_PUSH_ENABLED} solo
 * donde no hay Alloy, para no duplicar entradas.
 *
 * <p>La línea es el mismo JSON que escribe el log, con la etiqueta {@code event} que usa la
 * consulta, así {@link LokiModerationAuditQueryAdapter} la lee igual venga por donde venga. El
 * envío es asíncrono y un fallo solo se loguea: la acción de moderación ya ocurrió.
 */
@Component
public class LokiAuditPushClient {

  static final String EVENT_LABEL = "moderation_action";
  private static final String SERVICE_LABEL = "servers-service";
  private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(10);
  private static final Logger LOGGER = LoggerFactory.getLogger(LokiAuditPushClient.class);

  private final HttpClient httpClient;
  private final ObjectMapper json;
  private final boolean enabled;
  private final String baseUrl;
  private final String username;
  private final String password;

  public LokiAuditPushClient(
      HttpClient httpClient,
      ObjectMapper json,
      @Value("${loki.push-enabled:false}") boolean enabled,
      @Value("${loki.url:http://localhost:3100}") String baseUrl,
      @Value("${loki.username:}") String username,
      @Value("${loki.password:}") String password) {
    this.httpClient = httpClient;
    this.json = json;
    this.enabled = enabled;
    this.baseUrl = baseUrl.replaceAll("/+$", "");
    this.username = username;
    this.password = password;
  }

  public boolean enabled() {
    return enabled;
  }

  /** Envía un evento; los campos nulos se omiten, como en el log estructurado. */
  public void push(Map<String, Object> fields) {
    if (!enabled) {
      return;
    }
    HttpRequest request;
    try {
      request = request(body(fields, Instant.now()));
    } catch (RuntimeException failure) {
      LOGGER
          .atWarn()
          .addKeyValue("error.code", "AUDIT_LOKI_PUSH_FAILED")
          .addKeyValue("error.type", failure.getClass().getSimpleName())
          .log("Could not build the moderation audit push for Loki");
      return;
    }
    httpClient
        .sendAsync(request, HttpResponse.BodyHandlers.discarding())
        .whenComplete(
            (response, failure) -> {
              if (failure != null) {
                LOGGER
                    .atWarn()
                    .addKeyValue("error.code", "AUDIT_LOKI_PUSH_FAILED")
                    .addKeyValue("error.type", failure.getClass().getSimpleName())
                    .log("Could not push the moderation audit to Loki");
              } else if (response.statusCode() / 100 != 2) {
                LOGGER
                    .atWarn()
                    .addKeyValue("error.code", "AUDIT_LOKI_PUSH_REJECTED")
                    .addKeyValue("http.response.status_code", response.statusCode())
                    .log("Loki rejected the moderation audit push");
              }
            });
  }

  String body(Map<String, Object> fields, Instant at) {
    Map<String, Object> line = new LinkedHashMap<>();
    fields.forEach(
        (key, value) -> {
          if (value != null) {
            line.put(key, value instanceof Number ? value : value.toString());
          }
        });
    long nanos = at.getEpochSecond() * 1_000_000_000L + at.getNano();
    Map<String, Object> stream =
        Map.of(
            "stream",
            Map.of("event", EVENT_LABEL, "service_name", SERVICE_LABEL),
            "values",
            List.of(List.of(Long.toString(nanos), json.writeValueAsString(line))));
    return json.writeValueAsString(Map.of("streams", List.of(stream)));
  }

  private HttpRequest request(String body) {
    HttpRequest.Builder request =
        HttpRequest.newBuilder()
            .uri(URI.create(baseUrl + "/loki/api/v1/push"))
            .timeout(REQUEST_TIMEOUT)
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
    if (!username.isBlank()) {
      request.header(
          "Authorization",
          "Basic "
              + Base64.getEncoder()
                  .encodeToString((username + ":" + password).getBytes(StandardCharsets.UTF_8)));
    }
    return request.build();
  }
}
