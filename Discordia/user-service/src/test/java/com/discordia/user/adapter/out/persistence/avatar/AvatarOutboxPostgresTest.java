package com.discordia.user.adapter.out.persistence.avatar;

import static org.assertj.core.api.Assertions.*;

import com.discordia.user.adapter.out.persistence.repository.avatar.*;
import com.discordia.user.application.model.AvatarPublication;
import db.migration.V20__MigrateLegacyAvatarOutbox;
import jakarta.persistence.EntityManagerFactory;
import java.sql.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.migration.Context;
import org.junit.jupiter.api.*;
import org.springframework.context.annotation.*;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.orm.jpa.*;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

class AvatarOutboxPostgresTest {
  private static final PostgresFixture POSTGRES = new PostgresFixture();
  private static DataSource dataSource;
  private static JdbcTemplate jdbc;
  private static AnnotationConfigApplicationContext context;
  private static AvatarPublicationRepositoryAdapter adapter;
  private static AvatarOutboxRepository repository;
  private static final JsonMapper JSON = JsonMapper.builder().build();

  @BeforeAll
  static void start() {
    POSTGRES.start();
    dataSource =
        new DriverManagerDataSource(
            POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
    // Base aislada y nueva: ejecutar exactamente las migraciones históricas antes de probar la
    // conversión.
    Flyway.configure().dataSource(dataSource).target("18").load().migrate();
    jdbc = new JdbcTemplate(dataSource);
    Flyway.configure().dataSource(dataSource).load().migrate();
    context = new AnnotationConfigApplicationContext();
    context.registerBean(DataSource.class, () -> dataSource);
    context.register(JpaConfig.class);
    context.refresh();
    repository = context.getBean(AvatarOutboxRepository.class);
    adapter =
        new AvatarPublicationRepositoryAdapter(
            repository, new TransactionTemplate(context.getBean(PlatformTransactionManager.class)));
  }

  @AfterAll
  static void stop() {
    if (context != null) context.close();
    POSTGRES.stop();
  }

  @BeforeEach
  void clear() {
    jdbc.execute(
        "TRUNCATE avatar_outbox_legacy_source,avatar_outbox,avatar_deletion_inbox,avatar_deletions,outbox_events");
  }

  private UUID obligation(UUID upload, long number) {
    UUID deletion = UUID.randomUUID();
    jdbc.update(
        """
        INSERT INTO avatar_deletions(deletion_id,version,upload_id,objects,reason,not_before,
          request_number,event_id,retry_after) VALUES (?,0,?,'[]','REMOVED',
          statement_timestamp()-INTERVAL '2 days',?,?,statement_timestamp())
        """,
        deletion,
        upload,
        number,
        UUID.randomUUID());
    return deletion;
  }

  private void migrateLegacy() throws Exception {
    try (var connection = dataSource.getConnection()) {
      connection.setAutoCommit(false);
      var migrationContext = org.mockito.Mockito.mock(Context.class);
      org.mockito.Mockito.when(migrationContext.getConnection()).thenReturn(connection);
      try {
        new V20__MigrateLegacyAvatarOutbox().migrate(migrationContext);
        connection.commit();
      } catch (Exception failure) {
        connection.rollback();
        throw failure;
      }
    }
  }

  private UUID oldEvent(UUID deletion, UUID upload, long number) {
    UUID event = UUID.randomUUID();
    var notBefore =
        jdbc.queryForObject(
            "SELECT not_before FROM avatar_deletions WHERE deletion_id=?",
            (rs, row) -> rs.getTimestamp(1).toInstant(),
            deletion);
    String payload =
        JSON.writeValueAsString(
            Map.of(
                "event_id",
                event.toString(),
                "event_type",
                "AvatarObjectsDeletionRequested.v2",
                "deletion_id",
                deletion.toString(),
                "upload_id",
                upload.toString(),
                "request_no",
                number,
                "reason",
                "REMOVED",
                "not_before",
                notBefore.toString(),
                "objects",
                List.of(
                    Map.of(
                        "bucket",
                        "pending-bucket",
                        "object",
                        "pending/" + upload,
                        "generation",
                        10))));
    jdbc.update(
        """
        INSERT INTO outbox_events(event_id,event_type,routing_key,payload,created_at,attempts)
        VALUES (?,'AvatarObjectsDeletionRequested.v2','avatar.delete.v2',?,statement_timestamp(),0)
        """,
        event,
        payload);
    return event;
  }

  @Test
  void preservesSharedEventsAndCreatesOneNewMessagePerObligation() throws Exception {
    UUID upload = UUID.randomUUID(), deletion = obligation(upload, 2);
    UUID first = oldEvent(deletion, upload, 1), second = oldEvent(deletion, upload, 3);
    UUID unrelated = UUID.randomUUID();
    jdbc.update(
        """
        INSERT INTO outbox_events(event_id,event_type,routing_key,payload,created_at,attempts)
        VALUES (?,'UserSuspended.v1','auth.sessions','unchanged',statement_timestamp(),0)
        """,
        unrelated);
    var before = jdbc.queryForList("SELECT * FROM outbox_events ORDER BY event_id");
    migrateLegacy();
    assertThat(jdbc.queryForList("SELECT * FROM outbox_events ORDER BY event_id"))
        .isEqualTo(before);
    assertThat(
            repository.requestPayloads(deletion).stream()
                .map(JSON::readTree)
                .map(body -> body.get("request_no").asLong())
                .toList())
        .containsExactlyInAnyOrder(1L, 3L, 4L);
    assertThat(repository.count()).isEqualTo(1);
    var row = repository.findAll().getFirst();
    assertThat(row.getEventId()).isNotIn(first, second);
    var body = JSON.readTree(row.getPayload());
    assertThat(body.get("request_no").asLong()).isEqualTo(4);
    assertThat(body.has("objects")).isFalse();
    assertThat(body.get("event_type").asString()).isEqualTo("AvatarObjectsDeletionRequested.v3");
    assertThat(
            jdbc.queryForObject("SELECT count(*) FROM avatar_outbox_legacy_source", Integer.class))
        .isEqualTo(2);
  }

  @Test
  void reconstructsLegacyV1WithoutRewritingItsMessage() throws Exception {
    UUID upload = UUID.randomUUID(), event = UUID.randomUUID();
    String bucket = "pending-bucket", key = "pending/" + upload;
    Instant notBefore = Instant.parse("2026-10-10T12:00:00Z");
    String identity =
        "avatar-delete:"
            + upload
            + ":"
            + bucket.length()
            + ":"
            + bucket
            + ":"
            + key.length()
            + ":"
            + key
            + ":10";
    UUID originalId =
        UUID.nameUUIDFromBytes(identity.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    String payload =
        JSON.writeValueAsString(
            Map.of(
                "event_id",
                event.toString(),
                "event_type",
                "AvatarObjectsDeletionRequested.v1",
                "upload_id",
                upload.toString(),
                "reason",
                "REMOVED",
                "not_before",
                notBefore.toString(),
                "objects",
                List.of(Map.of("bucket", bucket, "object", key, "generation", 10))));
    jdbc.update(
        """
        INSERT INTO outbox_events(event_id,event_type,routing_key,payload,created_at,attempts)
        VALUES (?,'AvatarObjectsDeletionRequested.v1','avatar.delete.v1',?,statement_timestamp(),0)
        """,
        event,
        payload);
    migrateLegacy();
    assertThat(jdbc.queryForObject("SELECT deletion_id FROM avatar_deletions", UUID.class))
        .isEqualTo(originalId);
    assertThat(repository.findAll().getFirst().getDeletionId()).isEqualTo(originalId);
    assertThat(
            jdbc.queryForObject(
                "SELECT payload FROM outbox_events WHERE event_id=?", String.class, event))
        .isEqualTo(payload);
  }

  @Test
  void conflictingLegacyUploadRollsBackWithoutDiscardingAnything() {
    UUID deletion = obligation(UUID.randomUUID(), 1);
    oldEvent(deletion, UUID.randomUUID(), 2);
    assertThatThrownBy(this::migrateLegacy).isInstanceOf(IllegalStateException.class);
    assertThat(repository.count()).isZero();
    assertThat(jdbc.queryForObject("SELECT count(*) FROM outbox_events", Integer.class))
        .isEqualTo(1);
    assertThat(jdbc.queryForObject("SELECT request_number FROM avatar_deletions", Long.class))
        .isEqualTo(1);
  }

  @Test
  void doesNotPublishLegacyCleanupCausedOnlyByLogicalDeactivation() throws Exception {
    UUID upload = UUID.randomUUID(), deletion = obligation(upload, 1);
    jdbc.update(
        "UPDATE avatar_deletions SET reason='OWNER_INACTIVE' WHERE deletion_id=?", deletion);
    migrateLegacy();
    assertThat(repository.count()).isZero();
    assertThat(
            jdbc.queryForObject(
                "SELECT completed_at IS NULL AND withdrawn_at IS NOT NULL FROM avatar_deletions",
                Boolean.class))
        .isTrue();
  }

  @Test
  void realBrokerConfirmsJsonDeliveryAndReturnsUnroutableMessagesForDurableRetry()
      throws Exception {
    pending(2);
    var claimed = adapter.claim(2, Duration.ofMinutes(2));
    try (var broker = new LavinFixture()) {
      broker.start();
      var connections =
          new org.springframework.amqp.rabbit.connection.CachingConnectionFactory(
              "127.0.0.1", broker.port());
      connections.setPublisherConfirmType(
          org.springframework.amqp.rabbit.connection.CachingConnectionFactory.ConfirmType
              .CORRELATED);
      connections.setPublisherReturns(true);
      try {
        var rabbit = new org.springframework.amqp.rabbit.core.RabbitTemplate(connections);
        rabbit.setMandatory(true);
        var admin = new org.springframework.amqp.rabbit.core.RabbitAdmin(connections);
        var exchange =
            new org.springframework.amqp.core.TopicExchange("avatar.commands", true, false);
        var queue =
            new org.springframework.amqp.core.Queue(
                "avatar-integration-" + UUID.randomUUID(), true, false, false);
        var binding =
            org.springframework.amqp.core.BindingBuilder.bind(queue)
                .to(exchange)
                .with("avatar.delete.v3");
        admin.declareExchange(exchange);
        admin.declareQueue(queue);
        admin.declareBinding(binding);
        var publisher =
            new com.discordia.user.adapter.out.messaging.RabbitAvatarMessagePublisher(
                rabbit, com.discordia.user.AvatarVaultTestFixtures.avatarVault());
        var service =
            new com.discordia.user.application.service.AvatarOutboxPublicationService(
                adapter, publisher, Duration.ofSeconds(10), Duration.ofMinutes(5));
        assertThat(service.publish(claimed.getFirst())).isZero();
        var received = rabbit.receive(queue.getName(), 5000);
        assertThat(received).isNotNull();
        assertThat(received.getMessageProperties().getReceivedDeliveryMode())
            .isEqualTo(org.springframework.amqp.core.MessageDeliveryMode.PERSISTENT);
        assertThat(received.getMessageProperties().getMessageId())
            .isEqualTo(claimed.getFirst().eventId().toString());
        var body = JSON.readTree(received.getBody());
        assertThat(body.get("event_type").asString())
            .isEqualTo("AvatarObjectsDeletionRequested.v3");
        assertThat(body.has("objects")).isFalse();
        assertThat(repository.findById(claimed.getFirst().eventId()).orElseThrow().getPublishedAt())
            .isNotNull();

        admin.removeBinding(binding);
        var unrouted = claimed.getLast();
        assertThat(service.publish(unrouted)).isEqualTo(1);
        var pending = repository.findById(unrouted.eventId()).orElseThrow();
        assertThat(pending.getPublishedAt()).isNull();
        assertThat(pending.getAttempts()).isEqualTo(1);
        assertThat(pending.getPayload()).isEqualTo(unrouted.payload());
        admin.declareBinding(binding);
        jdbc.update(
            "UPDATE avatar_outbox SET next_attempt_at=statement_timestamp()-INTERVAL '1 second' WHERE event_id=?",
            unrouted.eventId());
        var recovered = adapter.claim(1, Duration.ofMinutes(2)).getFirst();
        assertThat(recovered.eventId()).isEqualTo(unrouted.eventId());
        assertThat(service.publish(recovered)).isZero();
        assertThat(rabbit.receive(queue.getName(), 5000).getMessageProperties().getMessageId())
            .isEqualTo(unrouted.eventId().toString());
      } finally {
        connections.destroy();
      }
    }
  }

  private void pending(int count) throws Exception {
    for (int i = 0; i < count; i++) obligation(UUID.randomUUID(), 1);
    migrateLegacy();
  }

  @Test
  void workersClaimDifferentBatchesAndExpiredTokensCannotComplete() throws Exception {
    pending(4);
    try (var pool = Executors.newFixedThreadPool(2)) {
      var barrier = new CyclicBarrier(2);
      Callable<List<AvatarPublication>> task =
          () -> {
            barrier.await();
            return adapter.claim(2, Duration.ofMinutes(2));
          };
      var futures = pool.invokeAll(List.of(task, task));
      var first = futures.get(0).get(15, TimeUnit.SECONDS);
      var second = futures.get(1).get(15, TimeUnit.SECONDS);
      assertThat(first).hasSize(2);
      assertThat(second).hasSize(2);
      assertThat(first.stream().map(AvatarPublication::eventId).toList())
          .doesNotContainAnyElementsOf(second.stream().map(AvatarPublication::eventId).toList());
      var lost = first.getFirst();
      jdbc.update(
          "UPDATE avatar_outbox SET lease_until=statement_timestamp()-INTERVAL '1 second' WHERE event_id=?",
          lost.eventId());
      var recovered = adapter.claim(1, Duration.ofMinutes(2)).getFirst();
      assertThat(recovered.eventId()).isEqualTo(lost.eventId());
      assertThat(recovered.token()).isNotEqualTo(lost.token());
      assertThat(adapter.confirm(lost)).isFalse();
      assertThat(adapter.fail(lost, Duration.ofSeconds(10))).isFalse();
      assertThat(adapter.confirm(recovered)).isTrue();
    }
  }

  @Test
  void failedPublicationWaitsAndKeepsItsIdentity() throws Exception {
    pending(1);
    var claim = adapter.claim(1, Duration.ofMinutes(2)).getFirst();
    assertThat(adapter.fail(claim, Duration.ofSeconds(10))).isTrue();
    assertThat(adapter.claim(1, Duration.ofMinutes(2))).isEmpty();
    var row = repository.findById(claim.eventId()).orElseThrow();
    assertThat(row.getAttempts()).isEqualTo(1);
    assertThat(row.getPublishedAt()).isNull();
    jdbc.update(
        "UPDATE avatar_outbox SET next_attempt_at=statement_timestamp()-INTERVAL '1 second'");
    var retry = adapter.claim(1, Duration.ofMinutes(2)).getFirst();
    assertThat(retry.eventId()).isEqualTo(claim.eventId());
    assertThat(retry.payload()).isEqualTo(claim.payload());
  }

  @Configuration(proxyBeanMethods = false)
  @EnableJpaRepositories(basePackageClasses = AvatarOutboxRepository.class)
  static class JpaConfig {
    @Bean
    LocalContainerEntityManagerFactoryBean entityManagerFactory(DataSource source) {
      var factory = new LocalContainerEntityManagerFactoryBean();
      factory.setDataSource(source);
      factory.setPackagesToScan("com.discordia.user.adapter.out.persistence.entity.avatar");
      factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
      factory.setJpaPropertyMap(
          Map.of(
              "hibernate.hbm2ddl.auto",
              "validate",
              "hibernate.physical_naming_strategy",
              "org.hibernate.boot.model.naming.PhysicalNamingStrategySnakeCaseImpl",
              "hibernate.jdbc.time_zone",
              "UTC"));
      return factory;
    }

    @Bean
    PlatformTransactionManager transactionManager(EntityManagerFactory factory) {
      return new JpaTransactionManager(factory);
    }
  }
}
