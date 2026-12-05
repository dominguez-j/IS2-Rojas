package com.discordia.bis.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.RETURNS_SELF;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.discordia.bis.BisApplication;
import com.discordia.bis.adapter.factory.pubsub.SubscriberFactory;
import com.discordia.bis.application.exception.InvalidServiceIdentity;
import com.discordia.bis.application.port.out.ContractVault;
import com.discordia.bis.application.port.out.ServiceIdentityVerifier;
import com.google.cloud.pubsub.v1.AckReplyConsumer;
import com.google.cloud.pubsub.v1.MessageReceiver;
import com.google.cloud.pubsub.v1.Subscriber;
import com.google.cloud.storage.Blob;
import com.google.cloud.storage.BlobId;
import com.google.cloud.storage.Storage;
import com.google.protobuf.ByteString;
import com.google.pubsub.v1.PubsubMessage;
import com.rabbitmq.client.ConnectionFactory;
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
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.core.Ordered;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestContext;
import org.springframework.test.context.TestExecutionListeners;
import org.springframework.test.context.bean.override.convention.TestBean;
import org.springframework.test.context.support.AbstractTestExecutionListener;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@EnabledIfSystemProperty(named = "bis.test.lavinmq", matches = "true")
@SpringBootTest(
    classes = BisApplication.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext
@TestExecutionListeners(
    listeners = MessageAttachmentFlowE2eTest.StopDependencies.class,
    mergeMode = TestExecutionListeners.MergeMode.MERGE_WITH_DEFAULTS)
class MessageAttachmentFlowE2eTest {
  private static final PostgresFixture POSTGRES = new PostgresFixture();
  private static final AttachmentStorageStub GCS = new AttachmentStorageStub();
  private static final AtomicReference<MessageReceiver> PUBSUB = new AtomicReference<>();
  private static final Map<UUID, Target> VISIBLE = new ConcurrentHashMap<>();
  private static final AtomicBoolean MESSAGING_UNAVAILABLE = new AtomicBoolean(false);
  private static final AtomicBoolean CHANNEL_VISIBLE = new AtomicBoolean(true);
  private static final UUID SERVER = UUID.randomUUID();
  private static final UUID CHANNEL = UUID.randomUUID();
  private static final UUID DM = UUID.randomUUID();
  private static final String ACTOR = "lucia";
  private static final String SECRET = "synthetic-fs-e2e-internal-credential";
  private static final String FILE_CONTENT = "adjunto de prueba";
  private static final JsonMapper JSON = JsonMapper.builder().build();
  private static HttpServer upstream;
  private static String brokerContainer;
  private static String brokerEndpoint;

  @LocalServerPort private int port;
  @Autowired private RabbitTemplate rabbit;
  @Autowired private JdbcTemplate database;

  @TestBean(methodName = "storageDouble")
  private Storage storage;

  @TestBean(methodName = "subscriberDouble")
  private SubscriberFactory subscriberFactory;

  @TestBean(methodName = "identityDouble")
  private ServiceIdentityVerifier identityVerifier;

  private final HttpClient http =
      HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
  private RabbitAdmin admin;
  private String confirmations;
  private String closed;
  private String deletions;
  private String closureRequests;

  @BeforeAll
  static void startDependencies() throws Exception {
    try {
      POSTGRES.start();
      brokerContainer =
          PostgresFixture.command(
              "docker",
              "run",
              "--detach",
              "--rm",
              "--label",
              "bis-test-fixture=true",
              "--publish",
              "127.0.0.1::5672",
              "cloudamqp/lavinmq:2.11.0");
      assertThat(brokerContainer).matches("[0-9a-f]{64}");
      brokerEndpoint = PostgresFixture.command("docker", "port", brokerContainer, "5672/tcp");
      assertThat(brokerEndpoint).matches("127\\.0\\.0\\.1:[0-9]+");
      var connection = new ConnectionFactory();
      connection.setHost("127.0.0.1");
      connection.setPort(
          Integer.parseInt(brokerEndpoint.substring(brokerEndpoint.indexOf(':') + 1)));
      connection.setConnectionTimeout(1000);
      await()
          .atMost(Duration.ofSeconds(20))
          .ignoreExceptions()
          .until(
              () -> {
                try (var ignored = connection.newConnection()) {
                  return true;
                }
              });
      upstream = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
      upstream.createContext("/objects/", GCS::serve);
      upstream.createContext(
          "/internal/message-attachments/", MessageAttachmentFlowE2eTest::messaging);
      upstream.createContext("/internal/servers/channels/", MessageAttachmentFlowE2eTest::servers);
      upstream.start();
      GCS.start(upstreamOrigin());
    } catch (Exception | AssertionError failure) {
      stopDependencies();
      throw failure;
    }
  }

  private static void stopDependencies() {
    if (upstream != null) {
      upstream.stop(0);
      upstream = null;
    }
    try {
      if (brokerContainer != null && brokerContainer.matches("[0-9a-f]{64}")) {
        PostgresFixture.command("docker", "rm", "--force", brokerContainer);
        brokerContainer = null;
      }
    } finally {
      POSTGRES.stop();
    }
  }

  static final class StopDependencies extends AbstractTestExecutionListener {
    @Override
    public int getOrder() {
      // After-class listeners run in reverse order. Let DirtiesContext stop FS first.
      return Ordered.HIGHEST_PRECEDENCE;
    }

    @Override
    public void afterTestClass(TestContext context) {
      stopDependencies();
    }
  }

  @DynamicPropertySource
  static void services(DynamicPropertyRegistry registry) {
    var properties =
        Map.ofEntries(
            Map.entry("spring.datasource.driver-class-name", "org.postgresql.Driver"),
            Map.entry("spring.datasource.url", POSTGRES.getJdbcUrl()),
            Map.entry("spring.datasource.username", POSTGRES.getUsername()),
            Map.entry("spring.datasource.password", POSTGRES.getPassword()),
            Map.entry(
                "spring.jpa.properties.hibernate.dialect",
                "org.hibernate.dialect.PostgreSQLDialect"),
            Map.entry("spring.jpa.hibernate.ddl-auto", "validate"),
            Map.entry("spring.flyway.enabled", "true"),
            Map.entry("spring.rabbitmq.addresses", "amqp://guest:guest@" + brokerEndpoint + "/"),
            Map.entry("spring.rabbitmq.publisher-confirm-type", "correlated"),
            Map.entry("spring.rabbitmq.publisher-returns", "true"),
            Map.entry("bis.tasks.enabled", "true"),
            Map.entry("bis.google.storage.enabled", "true"),
            Map.entry("bis.message-upload.enabled", "true"),
            Map.entry("bis.message-upload.confirmation.enabled", "true"),
            Map.entry(
                "bis.message-upload.confirmation.subscription",
                "projects/synthetic/subscriptions/attachments"),
            Map.entry("bis.message-upload.cleanup.enabled", "true"),
            Map.entry("bis.message-upload.linked-deletion.enabled", "true"),
            Map.entry("bis.message-upload.audience", "synthetic-fs"),
            Map.entry("bis.message-upload.caller", "messaging"),
            Map.entry("bis.message-upload.signer", "synthetic@synthetic.iam.gserviceaccount.com"),
            Map.entry("bis.message-upload.download.enabled", "true"),
            Map.entry("bis.message-upload.download.gateway-subject", "gateway"),
            Map.entry("bis.message-upload.download.messaging-origin", upstreamOrigin().toString()),
            Map.entry("bis.message-upload.download.servers-origin", upstreamOrigin().toString()),
            Map.entry("bis.validation.outbox-event-dispatch", "true"),
            Map.entry("vault.secret.internal-service", SECRET));
    properties.forEach((key, value) -> registry.add(key, () -> value));
  }

  static Storage storageDouble() {
    return GCS.client();
  }

  static SubscriberFactory subscriberDouble() {
    var factory = mock(SubscriberFactory.class);
    var subscriber = mock(Subscriber.class, RETURNS_SELF);
    when(factory.create(anyString(), any(MessageReceiver.class)))
        .thenAnswer(
            call -> {
              PUBSUB.set(call.getArgument(1));
              return subscriber;
            });
    when(subscriber.isRunning()).thenReturn(true);
    return factory;
  }

  static ServiceIdentityVerifier identityDouble() {
    return credential ->
        switch (credential) {
          case "ms-token" -> "messaging";
          case "gateway-token" -> "gateway";
          default -> throw new InvalidServiceIdentity();
        };
  }

  @BeforeEach
  void bindMessagingQueues() {
    admin = new RabbitAdmin(rabbit.getConnectionFactory());
    confirmations =
        bind(
            ContractVault.ATTACHMENT_CONFIRMATION_EXCHANGE,
            ContractVault.ATTACHMENT_CONFIRMATION_ROUTE);
    closed =
        bind(
            ContractVault.ATTACHMENT_CONFIRMATION_EXCHANGE,
            ContractVault.ATTACHMENT_REPLAY_CLOSED_ROUTE);
    deletions =
        bind(
            ContractVault.LINKED_ATTACHMENT_DELETION_EXCHANGE,
            ContractVault.LINKED_ATTACHMENT_DELETION_RESULT);
    closureRequests =
        bind(
            ContractVault.ATTACHMENT_CLEANUP_EXCHANGE,
            ContractVault.ATTACHMENT_CLEANUP_CLOSE_ROUTE);
  }

  @AfterEach
  void removeMessagingQueues() {
    if (admin == null) return;
    for (var queue : new String[] {confirmations, closed, deletions, closureRequests}) {
      if (queue != null) admin.deleteQueue(queue);
    }
  }

  @ParameterizedTest
  @ValueSource(booleans = {true, false})
  void recoversConfirmationAndDeletionResultsAndBlocksLatePuts(boolean channel) throws Exception {
    var target = new Target(channel);
    var grant = reserve(target);
    VISIBLE.put(grant.id(), target);
    var path = "/api/v1/attachments/" + grant.id() + "/download";
    assertThat(get(fs(path), "ms-token").statusCode()).isEqualTo(403);
    assertThat(get(fs(path), "gateway-token").statusCode()).isEqualTo(409);
    long generation = upload(grant);

    var finalizedAt = Instant.now();
    notifyFinalize(grant, generation, finalizedAt, Map.of());
    notifyFinalize(grant, generation, finalizedAt, Map.of());
    var original = receive(confirmations);
    assertThat(original.getMessageProperties().getMessageId()).isEqualTo(grant.id().toString());
    var body = JSON.readTree(original.getBody());
    assertThat(body.path("generation").asLong()).isEqualTo(generation);
    await()
        .atMost(Duration.ofSeconds(10))
        .untilAsserted(
            () ->
                assertThat(
                        database.queryForObject(
                            "SELECT state FROM outbox WHERE event_id = ?",
                            String.class,
                            grant.id()))
                    .isEqualTo("SENT"));

    // Messaging lost the original notice, so it asks FS to replay the same durable result.
    requestReplay(grant.id());
    var replayed = receive(confirmations);
    assertThat(replayed.getMessageProperties().getMessageId()).isEqualTo(grant.id().toString());
    assertThat(replayed.getBody()).containsExactly(original.getBody());

    if (channel) {
      CHANNEL_VISIBLE.set(false);
      try {
        assertThat(get(fs(path), "gateway-token").statusCode()).isEqualTo(403);
      } finally {
        CHANNEL_VISIBLE.set(true);
      }
    }
    var download = get(fs(path), "gateway-token");
    assertThat(download.statusCode()).isEqualTo(200);
    assertThat(download.headers().firstValue("Cache-Control")).contains("no-store");
    var signed = JSON.readTree(download.body());
    assertThat(signed.path("expires_in").asInt()).isEqualTo(300);
    var signedUrl = URI.create(signed.path("url").asString());
    assertThat(signedUrl.getQuery()).isEqualTo("generation=" + generation);
    assertThat(get(signedUrl, null).body()).isEqualTo(FILE_CONTENT);

    MESSAGING_UNAVAILABLE.set(true);
    try {
      assertThat(get(fs(path), "gateway-token").statusCode()).isEqualTo(503);
    } finally {
      MESSAGING_UNAVAILABLE.set(false);
    }
    VISIBLE.remove(grant.id());
    assertThat(get(fs(path), "gateway-token").statusCode()).isEqualTo(404);
    var deletion = UUID.randomUUID();
    var command =
        Map.of(
            "deletion_id",
            deletion,
            "upload_id",
            grant.id(),
            "actor_id",
            ACTOR,
            "message_id",
            target.messageId(),
            "scope_type",
            target.channel() ? "channel" : "dm",
            "scope_id",
            target.scopeId());
    send(
        ContractVault.LINKED_ATTACHMENT_DELETION_EXCHANGE,
        ContractVault.LINKED_ATTACHMENT_DELETION_REQUEST,
        deletion,
        command);
    var result = receive(deletions);
    assertThat(JSON.readTree(result.getBody()).path("result").asString()).isEqualTo("COMPLETED");
    assertThat(get(signedUrl, null).statusCode()).isEqualTo(404);
    var marker = marker(grant);
    assertThat(put(grant).statusCode()).isEqualTo(412);

    send(
        ContractVault.LINKED_ATTACHMENT_DELETION_EXCHANGE,
        ContractVault.LINKED_ATTACHMENT_DELETION_REQUEST,
        deletion,
        command);
    assertThat(receive(deletions).getBody()).containsExactly(result.getBody());
    assertThat(marker(grant).getGeneration()).isEqualTo(marker.getGeneration());
    requestReplay(grant.id());
    var terminal = receive(closed);
    assertThat(terminal.getMessageProperties().getMessageId()).isEqualTo(grant.id().toString());
    assertThat(JSON.readTree(terminal.getBody()).path("event_type").asString())
        .isEqualTo(ContractVault.ATTACHMENT_REPLAY_CLOSED_EVENT);
  }

  @Test
  void closesAnAbandonedReservationAndIgnoresTheMarkersFinalizeNotification() throws Exception {
    var grant = reserve(new Target(false));
    long generation = upload(grant);
    database.update(
        """
        UPDATE message_attachment_cleanup_dispatch
        SET eligible_at = statement_timestamp() - interval '1 second',
            next_dispatch_at = statement_timestamp() - interval '1 second',
            dispatch_token = NULL, dispatch_lease_until = NULL
        WHERE upload_id = ?
        """,
        grant.id());
    send(
        ContractVault.ATTACHMENT_CLEANUP_DELAYED_EXCHANGE,
        ContractVault.ATTACHMENT_CLEANUP_WAKE_ROUTE,
        grant.id(),
        Map.of("upload_id", grant.id()));
    var requested = JSON.readTree(receive(closureRequests).getBody());
    assertThat(requested.path("upload_id").asString()).isEqualTo(grant.id().toString());
    assertThat(requested.path("scope_type").asString()).isEqualTo("dm");
    send(
        ContractVault.ATTACHMENT_CLEANUP_EXCHANGE,
        ContractVault.ATTACHMENT_CLEANUP_RESULT_ROUTE,
        grant.id(),
        Map.of("upload_id", grant.id(), "result", "CLOSED"));

    await()
        .atMost(Duration.ofSeconds(10))
        .until(
            () ->
                GCS.observe(BlobId.of(AttachmentStorageStub.BUCKET, grant.key(), generation))
                    == null);
    var fence = marker(grant);
    notifyFinalize(
        grant,
        fence.getGeneration(),
        Instant.now(),
        Map.of(
            "size", "0", "contentType", fence.getContentType(), "metadata", fence.getMetadata()));
    assertThat(put(grant).statusCode()).isEqualTo(412);
    assertThat(marker(grant).getGeneration()).isEqualTo(fence.getGeneration());
    assertThat(
            database.queryForObject(
                "SELECT count(*) FROM outbox WHERE event_id = ?", Long.class, grant.id()))
        .isZero();
    assertThat(
            database.queryForObject(
                """
        SELECT count(*) FROM message_attachment_cleanup_generation
        WHERE upload_id = ? AND generation = ?
        """,
                Long.class,
                grant.id(),
                fence.getGeneration()))
        .isZero();
  }

  @Test
  void keepsAnUnroutableConfirmationAndRetriesAfterMessagingBindsItsQueue() throws Exception {
    admin.deleteQueue(confirmations);
    confirmations = null;
    var grant = reserve(new Target(false));
    long generation = upload(grant);

    notifyFinalize(grant, generation, Instant.now(), Map.of());

    await()
        .atMost(Duration.ofSeconds(5))
        .untilAsserted(
            () -> {
              assertThat(
                      database.queryForObject(
                          "SELECT technical_failures FROM worker_task WHERE task_key = ?",
                          Integer.class,
                          "outbox:" + grant.id()))
                  .isEqualTo(1);
              assertThat(
                      database.queryForObject(
                          "SELECT state FROM outbox WHERE event_id = ?", String.class, grant.id()))
                  .isEqualTo("PENDING");
            });
    confirmations =
        bind(
            ContractVault.ATTACHMENT_CONFIRMATION_EXCHANGE,
            ContractVault.ATTACHMENT_CONFIRMATION_ROUTE);

    // El backoff de publicación es 10 s y se duplica por intento; si un segundo intento falló antes
    // del binding, el próximo sale a los 20 s.
    var recovered = rabbit.receive(confirmations, 35000);
    assertThat(recovered)
        .as(
            "confirmation after restoring the binding; task at timeout: %s",
            recovered == null
                ? database.queryForMap(
                    """
                    SELECT state, technical_failures, last_failure_at, next_attempt_at,
                        statement_timestamp() AS database_time
                    FROM worker_task WHERE task_key = ?
                    """,
                    "outbox:" + grant.id())
                : "published")
        .isNotNull();
    assertThat(recovered.getMessageProperties().getMessageId()).isEqualTo(grant.id().toString());
    assertThat(JSON.readTree(recovered.getBody()).path("generation").asLong())
        .isEqualTo(generation);
    await()
        .atMost(Duration.ofSeconds(5))
        .untilAsserted(
            () ->
                assertThat(
                        database.queryForObject(
                            "SELECT state FROM outbox WHERE event_id = ?",
                            String.class,
                            grant.id()))
                    .isEqualTo("SENT"));
  }

  private Grant reserve(Target target) throws Exception {
    var destination =
        target.channel()
            ? Map.of("type", "CHANNEL", "server_id", SERVER, "channel_id", CHANNEL)
            : Map.of("type", "DM", "conversation_id", DM);
    var reply =
        request(
            HttpRequest.newBuilder(fs("/internal/v1/message-uploads"))
                .header("Authorization", "Bearer ms-token")
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .header("Content-Type", "application/json")
                .POST(
                    HttpRequest.BodyPublishers.ofString(
                        JSON.writeValueAsString(
                            Map.of(
                                "actor_id",
                                ACTOR,
                                "filename",
                                "archivo.txt",
                                "destination",
                                destination)))));
    assertThat(reply.statusCode()).isEqualTo(200);
    var body = JSON.readTree(reply.body());
    return new Grant(
        UUID.fromString(body.path("upload_id").asString()),
        URI.create(body.path("url").asString()),
        body.path("headers"));
  }

  private long upload(Grant grant) throws Exception {
    var response = put(grant);
    assertThat(response.statusCode()).isEqualTo(200);
    return Long.parseLong(response.headers().firstValue("X-Test-Generation").orElseThrow());
  }

  private HttpResponse<String> put(Grant grant) throws Exception {
    var request = HttpRequest.newBuilder(grant.url());
    grant
        .headers()
        .properties()
        .forEach(entry -> request.header(entry.getKey(), entry.getValue().asString()));
    return request(request.PUT(HttpRequest.BodyPublishers.ofString(FILE_CONTENT)));
  }

  private void notifyFinalize(
      Grant grant, long generation, Instant createdAt, Map<String, ?> attributes) {
    var payload = JSON.createObjectNode();
    payload.put("bucket", AttachmentStorageStub.BUCKET);
    payload.put("name", grant.key());
    payload.put("generation", Long.toString(generation));
    payload.put("size", Integer.toString(FILE_CONTENT.length()));
    payload.put("timeCreated", createdAt.toString());
    attributes.forEach((key, value) -> payload.set(key, JSON.valueToTree(value)));
    var notification =
        PubsubMessage.newBuilder()
            .setMessageId(UUID.randomUUID().toString())
            .putAttributes("eventType", "OBJECT_FINALIZE")
            .putAttributes("payloadFormat", "JSON_API_V1")
            .putAttributes("bucketId", AttachmentStorageStub.BUCKET)
            .putAttributes("objectId", grant.key())
            .putAttributes("objectGeneration", Long.toString(generation))
            .setData(ByteString.copyFromUtf8(JSON.writeValueAsString(payload)))
            .build();
    var acknowledgment = mock(AckReplyConsumer.class);
    PUBSUB.get().receiveMessage(notification, acknowledgment);
    verify(acknowledgment).ack();
    verify(acknowledgment, never()).nack();
  }

  private static Blob marker(Grant grant) {
    var marker = GCS.observe(BlobId.of(AttachmentStorageStub.BUCKET, grant.key()));
    assertThat(marker).isNotNull();
    assertThat(marker.getSize()).isZero();
    assertThat(marker.getMetadata()).containsEntry("bis-upload-id", grant.id().toString());
    return marker;
  }

  private void requestReplay(UUID uploadId) {
    send(
        ContractVault.ATTACHMENT_REPLAY_EXCHANGE,
        ContractVault.ATTACHMENT_REPLAY_REQUEST_ROUTE,
        uploadId,
        Map.of("event_type", ContractVault.ATTACHMENT_REPLAY_REQUEST_EVENT, "upload_id", uploadId));
  }

  private void send(String exchange, String route, UUID id, Map<String, ?> body) {
    rabbit.send(
        exchange,
        route,
        MessageBuilder.withBody(JSON.writeValueAsBytes(body))
            .setContentType("application/json")
            .setMessageId(id.toString())
            .build());
  }

  private String bind(String exchange, String route) {
    var name = "test.messaging." + UUID.randomUUID();
    admin.declareQueue(new Queue(name, true));
    admin.declareBinding(new Binding(name, Binding.DestinationType.QUEUE, exchange, route, null));
    return name;
  }

  private Message receive(String queue) {
    var message = rabbit.receive(queue, 15000);
    assertThat(message).as("event expected on %s", queue).isNotNull();
    return message;
  }

  private HttpResponse<String> get(URI uri, String bearer) throws Exception {
    var request = HttpRequest.newBuilder(uri).GET();
    if (bearer != null) request.header("Authorization", "Bearer " + bearer);
    if ("gateway-token".equals(bearer)) request.header("X-Download-Actor", ACTOR);
    return request(request);
  }

  private HttpResponse<String> request(HttpRequest.Builder request) throws Exception {
    return http.send(
        request.timeout(Duration.ofSeconds(5)).build(), HttpResponse.BodyHandlers.ofString());
  }

  private URI fs(String path) {
    return URI.create("http://127.0.0.1:" + port + path);
  }

  private static URI upstreamOrigin() {
    return URI.create("http://127.0.0.1:" + upstream.getAddress().getPort());
  }

  private static void messaging(HttpExchange exchange) throws IOException {
    try (exchange) {
      var segments = exchange.getRequestURI().getPath().split("/");
      var target = VISIBLE.get(UUID.fromString(segments[3]));
      var query = exchange.getRequestURI().getQuery();
      if (!internalGet(exchange)) {
        reply(exchange, 401, "");
      } else if (MESSAGING_UNAVAILABLE.get()) {
        reply(exchange, 503, "");
      } else if (target == null) {
        reply(exchange, 404, "");
      } else if (target.channel()
          && "channel-link".equals(segments[4])
          && ("channelId=" + CHANNEL).equals(query)) {
        reply(exchange, 204, "");
      } else if (!target.channel()
          && "dm-authorization".equals(segments[4])
          && ("conversationId=" + DM + "&username=" + ACTOR).equals(query)) {
        reply(exchange, 200, JSON.writeValueAsString(Map.of("message_id", target.messageId())));
      } else {
        reply(exchange, 501, "");
      }
    }
  }

  private static void servers(HttpExchange exchange) throws IOException {
    try (exchange) {
      if (!internalGet(exchange)) {
        reply(exchange, 401, "");
      } else if (("/internal/servers/channels/" + CHANNEL + "/authorization")
              .equals(exchange.getRequestURI().getPath())
          && ("username=" + ACTOR).equals(exchange.getRequestURI().getQuery())) {
        reply(
            exchange,
            200,
            JSON.writeValueAsString(
                Map.of(
                    "channelId",
                    CHANNEL,
                    "serverId",
                    SERVER,
                    "type",
                    "TEXT",
                    "permissions",
                    CHANNEL_VISIBLE.get() ? List.of("view_channels") : List.of())));
      } else {
        reply(exchange, 501, "");
      }
    }
  }

  private static boolean internalGet(HttpExchange exchange) {
    return "GET".equals(exchange.getRequestMethod())
        && ("Internal " + SECRET).equals(exchange.getRequestHeaders().getFirst("Authorization"));
  }

  private static void reply(HttpExchange exchange, int status, String body) throws IOException {
    var bytes = body.getBytes(StandardCharsets.UTF_8);
    exchange.getResponseHeaders().set("Content-Type", "application/json");
    exchange.sendResponseHeaders(status, bytes.length == 0 ? -1 : bytes.length);
    if (bytes.length > 0) exchange.getResponseBody().write(bytes);
  }

  private record Grant(UUID id, URI url, JsonNode headers) {
    String key() {
      return url.getPath().substring("/objects/".length());
    }
  }

  private record Target(boolean channel, UUID messageId) {
    Target(boolean channel) {
      this(channel, UUID.randomUUID());
    }

    UUID scopeId() {
      return channel ? CHANNEL : DM;
    }
  }
}
