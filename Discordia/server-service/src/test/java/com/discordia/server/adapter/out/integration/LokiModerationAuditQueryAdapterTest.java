package com.discordia.server.adapter.out.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.discordia.server.domain.exception.moderation.AuditLogUnavailableException;
import com.discordia.server.domain.model.ModerationAction;
import com.discordia.server.domain.model.ModerationAuditEntry;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class LokiModerationAuditQueryAdapterTest {

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000700");
  private static final UUID OTHER_SERVER_ID =
      UUID.fromString("00000000-0000-0000-0000-000000000701");
  private static final UUID CHANNEL_ID = UUID.fromString("00000000-0000-0000-0000-000000000702");
  private static final UUID MESSAGE_ID = UUID.fromString("00000000-0000-0000-0000-000000000703");

  private HttpServer server;
  private LokiModerationAuditQueryAdapter adapter;

  @BeforeEach
  void setUp() throws IOException {
    server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
    server.start();
    adapter =
        new LokiModerationAuditQueryAdapter(
            HttpClient.newHttpClient(),
            JsonMapper.builder().build(),
            "http://localhost:" + server.getAddress().getPort(),
            "",
            "",
            3600);
  }

  @AfterEach
  void tearDown() {
    server.stop(0);
  }

  @Test
  void shouldFilterByServerAndParseTheStructuredFields() {
    server.createContext(
        "/loki/api/v1/query_range",
        exchange -> {
          String body =
              """
              {"data":{"result":[{"values":[
                ["1700000000000000000","{\\"event\\":\\"moderation_action\\",\\"server_id\\":\\"%s\\",\\"actor\\":\\"mateo\\",\\"action\\":\\"channel_created\\",\\"target\\":\\"general\\",\\"channel_id\\":\\"%s\\",\\"created_at\\":\\"2026-10-06T12:00:00Z\\"}"],
                ["1700000001000000000","{\\"event\\":\\"moderation_action\\",\\"server_id\\":\\"%s\\",\\"actor\\":\\"ana\\",\\"action\\":\\"message_deleted\\",\\"message_id\\":\\"%s\\",\\"channel_id\\":\\"%s\\",\\"created_at\\":\\"2026-10-06T13:00:00Z\\"}"],
                ["1700000002000000000","{\\"event\\":\\"moderation_action\\",\\"server_id\\":\\"%s\\",\\"actor\\":\\"otro\\",\\"action\\":\\"mute\\",\\"target\\":\\"lucia\\",\\"created_at\\":\\"2026-10-06T14:00:00Z\\"}"]
              ]}]}}
              """
                  .formatted(
                      SERVER_ID, CHANNEL_ID, SERVER_ID, MESSAGE_ID, CHANNEL_ID, OTHER_SERVER_ID);
          byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
          exchange.getResponseHeaders().add("Content-Type", "application/json");
          exchange.sendResponseHeaders(200, bytes.length);
          exchange.getResponseBody().write(bytes);
          exchange.close();
        });

    List<ModerationAuditEntry> entries = adapter.findByServerId(SERVER_ID, null, 100);

    assertThat(entries).hasSize(2);
    assertThat(entries.get(0).action()).isEqualTo(ModerationAction.MESSAGE_DELETED);
    assertThat(entries.get(0).entryId()).isEqualTo(1_700_000_001_000_000_000L);
    assertThat(entries.get(0).actor()).isEqualTo("ana");
    assertThat(entries.get(0).messageId()).isEqualTo(MESSAGE_ID);
    assertThat(entries.get(0).channelId()).isEqualTo(CHANNEL_ID);
    assertThat(entries.get(0).createdAt()).isEqualTo(Instant.parse("2026-10-06T13:00:00Z"));

    assertThat(entries.get(1).action()).isEqualTo(ModerationAction.CHANNEL_CREATED);
    assertThat(entries.get(1).target()).isEqualTo("general");
    assertThat(entries.get(1).channelId()).isEqualTo(CHANNEL_ID);
  }

  @Test
  void shouldUnwrapCloudLoggingEnvelopeLines() {
    server.createContext(
        "/loki/api/v1/query_range",
        exchange -> {
          String body =
              """
              {"data":{"result":[{"values":[
                ["1700000003000000000","{\\"insertId\\":\\"a\\",\\"logName\\":\\"projects/p/logs/run.googleapis.com%%2Fstdout\\",\\"jsonPayload\\":{\\"event\\":\\"moderation_action\\",\\"server_id\\":\\"%s\\",\\"actor\\":\\"chon\\",\\"action\\":\\"channel_updated\\",\\"channel_id\\":\\"%s\\",\\"new_name\\":\\"anuncios\\",\\"created_at\\":\\"2026-11-11T03:50:16.168162442Z\\"},\\"timestamp\\":\\"2026-11-11T03:50:16.168253Z\\"}"],
                ["1700000004000000000","{\\"insertId\\":\\"b\\",\\"jsonPayload\\":{\\"event\\":\\"moderation_action\\",\\"server_id\\":\\"%s\\",\\"actor\\":\\"otro\\",\\"action\\":\\"mute\\",\\"target\\":\\"lucia\\",\\"created_at\\":\\"2026-11-11T04:00:00Z\\"}}"]
              ]}]}}
              """
                  .formatted(SERVER_ID, CHANNEL_ID, OTHER_SERVER_ID);
          byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
          exchange.getResponseHeaders().add("Content-Type", "application/json");
          exchange.sendResponseHeaders(200, bytes.length);
          exchange.getResponseBody().write(bytes);
          exchange.close();
        });

    List<ModerationAuditEntry> entries = adapter.findByServerId(SERVER_ID, null, 100);

    assertThat(entries).hasSize(1);
    assertThat(entries.get(0).actor()).isEqualTo("chon");
    assertThat(entries.get(0).action()).isEqualTo(ModerationAction.CHANNEL_UPDATED);
    assertThat(entries.get(0).newName()).isEqualTo("anuncios");
    assertThat(entries.get(0).channelId()).isEqualTo(CHANNEL_ID);
    assertThat(entries.get(0).createdAt())
        .isEqualTo(Instant.parse("2026-11-11T03:50:16.168162442Z"));
  }

  @Test
  void shouldAskLokiOnlyForTheRequestedServer() {
    AtomicReference<String> query = new AtomicReference<>();
    server.createContext(
        "/loki/api/v1/query_range",
        exchange -> {
          query.set(
              java.net.URLDecoder.decode(
                  exchange.getRequestURI().getRawQuery(), StandardCharsets.UTF_8));
          byte[] bytes = "{\"data\":{\"result\":[]}}".getBytes(StandardCharsets.UTF_8);
          exchange.sendResponseHeaders(200, bytes.length);
          exchange.getResponseBody().write(bytes);
          exchange.close();
        });

    adapter.findByServerId(SERVER_ID, null, 100);

    assertThat(query.get())
        .contains("query={event=\"moderation_action\"} |= \"" + SERVER_ID + "\"");
  }

  @Test
  void shouldFailWhenLokiReturnsAnError() {
    server.createContext(
        "/loki/api/v1/query_range",
        exchange -> {
          exchange.sendResponseHeaders(500, -1);
          exchange.close();
        });

    assertThatThrownBy(() -> adapter.findByServerId(SERVER_ID, null, 100))
        .isInstanceOf(AuditLogUnavailableException.class)
        .hasMessageContaining("HTTP 500");
  }

  @Test
  void shouldFailAsUnavailableWhenLokiCannotBeReached() {
    server.stop(0);

    assertThatThrownBy(() -> adapter.findByServerId(SERVER_ID, null, 100))
        .isInstanceOf(AuditLogUnavailableException.class);
  }

  @Test
  void shouldUseTheCursorAsEndAndTheRequestedLimit() {
    AtomicReference<String> query = new AtomicReference<>();
    long before = Instant.now().toEpochMilli() * 1_000_000;
    server.createContext(
        "/loki/api/v1/query_range",
        exchange -> {
          query.set(
              java.net.URLDecoder.decode(
                  exchange.getRequestURI().getRawQuery(), StandardCharsets.UTF_8));
          respond(exchange, "{\"data\":{\"result\":[]}}");
        });

    adapter.findByServerId(SERVER_ID, before, 50);

    assertThat(query.get()).contains("&end=" + before).contains("&limit=50");
  }

  @Test
  void shouldReturnEntriesOlderThanTheCursorOrderedByEntryIdAndCappedAtTheLimit() {
    long now = Instant.now().toEpochMilli() * 1_000_000;
    long newest = now - 1_000_000_000L;
    long second = now - 2_000_000_000L;
    long third = now - 3_000_000_000L;
    long oldest = now - 4_000_000_000L;
    server.createContext(
        "/loki/api/v1/query_range",
        exchange ->
            respond(
                exchange,
                """
                {"data":{"result":[
                  {"values":[%s,%s]},
                  {"values":[%s,%s]}
                ]}}
                """
                    .formatted(
                        line(newest, "2026-10-06T15:00:00Z"),
                        line(oldest, "2026-10-06T12:00:00Z"),
                        line(second, "2026-10-06T14:00:00Z"),
                        line(third, "2026-10-06T13:00:00Z"))));

    List<ModerationAuditEntry> entries = adapter.findByServerId(SERVER_ID, newest, 2);

    assertThat(entries).extracting(ModerationAuditEntry::entryId).containsExactly(second, third);
  }

  @Test
  void shouldNotQueryLokiWhenTheCursorIsOutsideTheLookbackWindow() {
    AtomicReference<String> query = new AtomicReference<>();
    server.createContext(
        "/loki/api/v1/query_range",
        exchange -> {
          query.set(exchange.getRequestURI().getRawQuery());
          respond(exchange, "{\"data\":{\"result\":[]}}");
        });

    assertThat(adapter.findByServerId(SERVER_ID, 1L, 100)).isEmpty();
    assertThat(query.get()).isNull();
  }

  private static String line(long entryId, String createdAt) {
    return "[\"%d\",\"{\\\"event\\\":\\\"moderation_action\\\",\\\"server_id\\\":\\\"%s\\\",\\\"actor\\\":\\\"mateo\\\",\\\"action\\\":\\\"mute\\\",\\\"target\\\":\\\"lucia\\\",\\\"created_at\\\":\\\"%s\\\"}\"]"
        .formatted(entryId, SERVER_ID, createdAt);
  }

  private static void respond(com.sun.net.httpserver.HttpExchange exchange, String body)
      throws IOException {
    byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
    exchange.sendResponseHeaders(200, bytes.length);
    exchange.getResponseBody().write(bytes);
    exchange.close();
  }
}
