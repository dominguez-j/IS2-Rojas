package com.discordia.server.adapter.out.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.discordia.server.domain.model.ModerationAction;
import com.discordia.server.domain.model.ModerationAuditEntry;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class LokiAuditPushClientTest {

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000700");
  private static final UUID CHANNEL_ID = UUID.fromString("00000000-0000-0000-0000-000000000702");
  private static final Instant NOW = Instant.parse("2026-11-28T19:32:15Z");

  private final JsonMapper json = JsonMapper.builder().build();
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

  private String url() {
    return "http://localhost:" + server.getAddress().getPort();
  }

  private LokiAuditPushClient client(boolean enabled) {
    return new LokiAuditPushClient(
        HttpClient.newHttpClient(), json, enabled, url() + "/", "123", "token");
  }

  private static Map<String, Object> channelCreated() {
    var entry =
        ModerationAuditEntry.forChannelAction(
            SERVER_ID, "mateo", ModerationAction.CHANNEL_CREATED, CHANNEL_ID, "general", NOW);
    Map<String, Object> fields = new LinkedHashMap<>();
    fields.put("event", "moderation_action");
    fields.put("server_id", entry.serverId());
    fields.put("actor", entry.actor());
    fields.put("action", entry.action().code());
    fields.put("target", entry.target());
    fields.put("channel_id", entry.channelId());
    fields.put("reason", null);
    fields.put("words_count", 3);
    fields.put("created_at", entry.createdAt());
    return fields;
  }

  @Test
  void disabledDoesNotCallLoki() throws Exception {
    var called = new AtomicReference<Boolean>(false);
    server.createContext(
        "/loki/api/v1/push",
        exchange -> {
          called.set(true);
          exchange.sendResponseHeaders(204, -1);
          exchange.close();
        });

    client(false).push(channelCreated());
    Thread.sleep(200);

    assertThat(called.get()).isFalse();
  }

  @Test
  void pushesTheEventWithTheLabelTheQueryUsesAndBasicAuth() {
    var body = new AtomicReference<String>();
    var auth = new AtomicReference<String>();
    server.createContext(
        "/loki/api/v1/push",
        exchange -> {
          auth.set(exchange.getRequestHeaders().getFirst("Authorization"));
          body.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
          exchange.sendResponseHeaders(204, -1);
          exchange.close();
        });

    client(true).push(channelCreated());

    await().atMost(Duration.ofSeconds(5)).until(() -> body.get() != null);
    JsonNode stream = json.readTree(body.get()).path("streams").get(0);
    assertThat(stream.path("stream").path("event").asText()).isEqualTo("moderation_action");
    assertThat(auth.get()).startsWith("Basic ");
    JsonNode line = json.readTree(stream.path("values").get(0).get(1).asText());
    assertThat(line.path("server_id").asText()).isEqualTo(SERVER_ID.toString());
    assertThat(line.path("action").asText()).isEqualTo("channel_created");
    assertThat(line.path("words_count").asInt()).isEqualTo(3);
    assertThat(line.path("created_at").asText()).isEqualTo(NOW.toString());
    // Los nulos se omiten, como en el log estructurado.
    assertThat(line.has("reason")).isFalse();
  }

  @Test
  void aRejectedPushDoesNotFailTheModerationAction() {
    var rejected = new AtomicReference<Boolean>(false);
    server.createContext(
        "/loki/api/v1/push",
        exchange -> {
          rejected.set(true);
          exchange.sendResponseHeaders(401, -1);
          exchange.close();
        });

    client(true).push(channelCreated());

    await().atMost(Duration.ofSeconds(5)).until(rejected::get);
  }

  @Test
  void theQueryAdapterReadsWhatThePushSends() {
    var client = client(true);
    String pushed = client.body(channelCreated(), NOW);
    JsonNode values = json.readTree(pushed).path("streams").get(0).path("values");
    String lokiResponse =
        "{\"data\":{\"result\":[{\"stream\":{\"event\":\"moderation_action\"},\"values\":"
            + values
            + "}]}}";
    server.createContext(
        "/loki/api/v1/query_range",
        exchange -> {
          byte[] bytes = lokiResponse.getBytes(StandardCharsets.UTF_8);
          exchange.sendResponseHeaders(200, bytes.length);
          exchange.getResponseBody().write(bytes);
          exchange.close();
        });
    var query =
        new LokiModerationAuditQueryAdapter(HttpClient.newHttpClient(), json, url(), "", "", 3600);

    var entries = query.findByServerId(SERVER_ID, null, 50);

    assertThat(entries).hasSize(1);
    assertThat(entries.getFirst().action()).isEqualTo(ModerationAction.CHANNEL_CREATED);
    assertThat(entries.getFirst().actor()).isEqualTo("mateo");
    assertThat(entries.getFirst().channelId()).isEqualTo(CHANNEL_ID);
  }
}
