package com.discordia.server.adapter.out.integration;

import com.discordia.server.application.port.out.ModerationAuditQueryPort;
import com.discordia.server.domain.exception.moderation.AuditLogUnavailableException;
import com.discordia.server.domain.model.ModerationAction;
import com.discordia.server.domain.model.ModerationAuditEntry;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Component
public class LokiModerationAuditQueryAdapter implements ModerationAuditQueryPort {

  private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(10);
  private static final long DEFAULT_LOOKBACK_SECONDS = 2_592_000;

  private final HttpClient httpClient;
  private final ObjectMapper json;
  private final String baseUrl;
  private final String username;
  private final String password;
  private final long lookbackSeconds;

  public LokiModerationAuditQueryAdapter(
      HttpClient httpClient,
      ObjectMapper json,
      @Value("${loki.url:http://localhost:3100}") String baseUrl,
      @Value("${loki.username:}") String username,
      @Value("${loki.password:}") String password,
      @Value("${loki.audit-lookback-seconds:2592000}") long lookbackSeconds) {
    this.httpClient = httpClient;
    this.json = json;
    this.baseUrl = baseUrl;
    this.username = username;
    this.password = password;
    this.lookbackSeconds = lookbackSeconds > 0 ? lookbackSeconds : DEFAULT_LOOKBACK_SECONDS;
  }

  @Override
  public List<ModerationAuditEntry> findByServerId(UUID serverId, Long before, int limit) {
    long startNanos = Instant.now().minusSeconds(lookbackSeconds).toEpochMilli() * 1_000_000;
    // El entryId es el timestamp de Loki en nanosegundos, así que el cursor es directamente el
    // `end` de la consulta. Loki lo trata como exclusivo y además se filtra abajo por las dudas.
    long endNanos = before != null ? before : Instant.now().toEpochMilli() * 1_000_000;
    if (endNanos <= startNanos) {
      return List.of();
    }
    // El filtro de línea por server_id hace que Loki devuelva solo las entradas del servidor:
    // sin él el límite de 1000 se reparte entre todos los servidores. Se usa un filtro de texto
    // (no `| json`) porque en la nube el log viene envuelto en el LogEntry de Cloud Logging.
    String logQuery = "{event=\"moderation_action\"} |= \"" + serverId + "\"";
    String query =
        baseUrl
            + "/loki/api/v1/query_range?query="
            + encode(logQuery)
            + "&start="
            + startNanos
            + "&end="
            + endNanos
            + "&limit="
            + limit
            + "&direction=backward";

    HttpRequest.Builder request =
        HttpRequest.newBuilder()
            .uri(URI.create(query))
            .timeout(REQUEST_TIMEOUT)
            .GET()
            .header("Accept", "application/json");
    if (!username.isBlank()) {
      request.header(
          "Authorization",
          "Basic "
              + java.util.Base64.getEncoder()
                  .encodeToString((username + ":" + password).getBytes(StandardCharsets.UTF_8)));
    }

    try {
      HttpResponse<String> response =
          httpClient.send(request.build(), HttpResponse.BodyHandlers.ofString());
      if (response.statusCode() != 200) {
        throw new AuditLogUnavailableException(
            "Loki audit query failed with HTTP " + response.statusCode());
      }
      return parseEntries(serverId, before, limit, json.readTree(response.body()));
    } catch (IOException e) {
      throw new AuditLogUnavailableException("Could not query Loki for moderation audit", e);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new AuditLogUnavailableException("Loki audit query was interrupted", e);
    }
  }

  private List<ModerationAuditEntry> parseEntries(
      UUID serverId, Long before, int limit, JsonNode response) {
    List<ModerationAuditEntry> entries = new ArrayList<>();
    JsonNode results = response.path("data").path("result");
    for (JsonNode stream : results) {
      for (JsonNode value : stream.path("values")) {
        if (value.size() < 2) {
          continue;
        }
        long entryId = value.get(0).asLong();
        if (before != null && entryId >= before) {
          continue;
        }
        JsonNode event = parseLine(value.get(1).asText());
        if (serverId.toString().equals(event.path("server_id").asText())) {
          entries.add(toEntry(entryId, event));
        }
      }
    }
    // Se ordena por entryId (y no por createdAt) para que el orden coincida con el cursor.
    return entries.stream()
        .sorted(Comparator.comparing(ModerationAuditEntry::entryId).reversed())
        .limit(limit)
        .toList();
  }

  private JsonNode parseLine(String line) {
    JsonNode entry;
    try {
      entry = json.readTree(line);
    } catch (RuntimeException e) {
      throw new IllegalStateException("Loki returned an invalid structured moderation log", e);
    }
    // En la nube la línea de Loki es el LogEntry de Cloud Logging: el log estructurado del
    // server vive adentro de `jsonPayload`. En local la línea ya es el log crudo.
    JsonNode payload = entry.get("jsonPayload");
    return payload != null && payload.isObject() ? payload : entry;
  }

  private ModerationAuditEntry toEntry(long entryId, JsonNode event) {
    return new ModerationAuditEntry(
        entryId,
        UUID.fromString(event.path("server_id").asText()),
        event.path("actor").asText(),
        ModerationAction.fromCode(event.path("action").asText()),
        nullableText(event, "target"),
        nullableText(event, "role"),
        Instant.parse(event.path("created_at").asText()),
        nullableText(event, "reason"),
        nullableLong(event, "report_id"),
        nullableUuid(event, "channel_id"),
        nullableUuid(event, "category_id"),
        nullableUuid(event, "message_id"),
        nullableText(event, "old_name"),
        nullableText(event, "new_name"),
        nullableText(event, "old_description"),
        nullableText(event, "new_description"),
        nullableLong(event, "old_default_role_id"),
        nullableLong(event, "new_default_role_id"),
        nullableInteger(event, "words_count"),
        nullableText(event, "report_status"),
        nullableText(event, "actions_taken"),
        nullableText(event, "target_username"));
  }

  private String nullableText(JsonNode event, String field) {
    JsonNode value = event.get(field);
    return value == null || value.isNull() || value.asText().isBlank() ? null : value.asText();
  }

  private Long nullableLong(JsonNode event, String field) {
    JsonNode value = event.get(field);
    if (value == null || value.isNull() || value.asText().isBlank()) {
      return null;
    }
    return value.isNumber() ? value.asLong() : Long.valueOf(value.asText());
  }

  private Integer nullableInteger(JsonNode event, String field) {
    JsonNode value = event.get(field);
    if (value == null || value.isNull() || value.asText().isBlank()) {
      return null;
    }
    return value.isNumber() ? value.asInt() : Integer.valueOf(value.asText());
  }

  private UUID nullableUuid(JsonNode event, String field) {
    String value = nullableText(event, field);
    return value == null ? null : UUID.fromString(value);
  }

  private String encode(String value) {
    return URLEncoder.encode(value, StandardCharsets.UTF_8);
  }
}
