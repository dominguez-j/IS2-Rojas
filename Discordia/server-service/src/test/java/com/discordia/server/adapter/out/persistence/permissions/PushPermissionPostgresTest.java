package com.discordia.server.adapter.out.persistence.permissions;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

@EnabledIfEnvironmentVariable(named = "SS_TEST_PUSH_JDBC_URL", matches = ".+")
class PushPermissionPostgresTest {
  private final String schema = "push_test_" + UUID.randomUUID().toString().replace("-", "");
  private JdbcClient admin;
  private JdbcClient jdbc;
  private TransactionTemplate transactions;
  private PostgresPushPermissionChanges changes;
  private PostgresPushPermissionDelivery delivery;

  @BeforeEach
  void createSchema() {
    String url = System.getenv("SS_TEST_PUSH_JDBC_URL");
    admin = JdbcClient.create(new DriverManagerDataSource(url, "discordia", "discordia"));
    admin.sql("CREATE SCHEMA " + schema).update();
    var source =
        new DriverManagerDataSource(
            url + (url.contains("?") ? "&" : "?") + "currentSchema=" + schema,
            "discordia",
            "discordia");
    new ResourceDatabasePopulator(
            new ClassPathResource("db/migration/V38__push_permission_revisions.sql"),
            new ClassPathResource("db/migration/V39__push_permission_generation_jobs.sql"),
            new ClassPathResource("db/migration/V40__push_permission_recovery.sql"))
        .execute(source);
    jdbc = JdbcClient.create(source);
    transactions = new TransactionTemplate(new DataSourceTransactionManager(source));
    changes = new PostgresPushPermissionChanges(jdbc, new ObjectMapper(), event -> {});
    delivery = new PostgresPushPermissionDelivery(jdbc);
  }

  @AfterEach
  void dropSchema() {
    if (admin != null) admin.sql("DROP SCHEMA " + schema + " CASCADE").update();
  }

  @Test
  void upgradesTheAzureSchemaFromVersion37() {
    var configuration =
        Flyway.configure()
            .dataSource(System.getenv("SS_TEST_PUSH_JDBC_URL"), "discordia", "discordia")
            .defaultSchema(schema + "_upgrade");
    try {
      var azure = configuration.target("37").load();
      azure.migrate();
      assertThat(azure.info().current().getVersion().getVersion()).isEqualTo("37");

      var notifications = configuration.target("40").load();
      assertThat(notifications.migrate().migrationsExecuted).isEqualTo(3);
      assertThat(notifications.info().current().getVersion().getVersion()).isEqualTo("40");
    } finally {
      admin.sql("DROP SCHEMA IF EXISTS " + schema + "_upgrade CASCADE").update();
    }
  }

  @Test
  void aReplicaCanResumeAnExpiredRecoveryWindowAndFenceItsFormerOwner() {
    var first = new PostgresPushPermissionRecovery(jdbc);
    var second = new PostgresPushPermissionRecovery(jdbc);
    var one = CompletableFuture.supplyAsync(first::claim);
    var two = CompletableFuture.supplyAsync(second::claim);
    var claims = List.of(one.join(), two.join());
    assertThat(claims.stream().filter(java.util.Optional::isPresent)).hasSize(1);
    var original = claims.stream().flatMap(java.util.Optional::stream).findFirst().orElseThrow();
    assertThat(first.busy()).isTrue();
    jdbc.sql("UPDATE push_permission_recovery SET lease_until = clock_timestamp()").update();

    var recovered = second.claim().orElseThrow();
    assertThat(recovered.cutoff()).isEqualTo(original.cutoff());
    assertThat(recovered.token()).isNotEqualTo(original.token());
    first.complete(original);
    assertThat(first.renew(original)).isFalse();
    assertThat(second.renew(recovered)).isTrue();
    second.complete(recovered);
    assertThat(first.claim()).isEmpty();
    assertThat(first.busy()).isFalse();
  }

  @Test
  void recoveryClaimsOnlyObligationsDueAtItsCutoffAcrossBatches() {
    jdbc.sql("UPDATE push_permission_delivery_state SET generation = 2").update();
    for (int i = 0; i < 6; i++) {
      changes.record(
          UUID.randomUUID(), UUID.randomUUID(), List.of(), List.of(), "changed", Instant.now());
    }
    var recovery = new PostgresPushPermissionRecovery(jdbc);
    var window = recovery.claim().orElseThrow();
    var later = UUID.randomUUID();
    changes.record(later, UUID.randomUUID(), List.of(), List.of(), "changed", Instant.now());
    jdbc.sql(
            "UPDATE push_permission_obligations SET next_attempt_at = :cutoff + interval '1 ms' WHERE event_id = :id")
        .param("cutoff", window.cutoff(), java.sql.Types.TIMESTAMP_WITH_TIMEZONE)
        .param("id", later)
        .update();

    for (int i = 0; i < 6; i++) {
      var work = delivery.claim(window.cutoff()).orElseThrow();
      assertThat(work.eventId()).isNotEqualTo(later);
      delivery.release(work, null);
    }
    assertThat(delivery.claim(window.cutoff())).isEmpty();
    assertThat(delivery.claim().orElseThrow().eventId()).isEqualTo(later);
  }

  @Test
  void rollbackLeavesNeitherRevisionNorDeliveryObligation() {
    UUID server = UUID.randomUUID();
    UUID event = UUID.randomUUID();
    transactions.executeWithoutResult(
        status -> {
          changes.record(event, server, List.of(), List.of("ana"), "member_left", Instant.now());
          assertThat(changes.membershipsRevision("ana")).isEqualTo(1);
          status.setRollbackOnly();
        });

    assertThat(changes.membershipsRevision("ana")).isZero();
    assertThat(changes.readersRevision(server)).isZero();
    assertThat(
            jdbc.sql("SELECT count(*) FROM push_permission_obligations").query(Long.class).single())
        .isZero();
  }

  @Test
  void distinctReplicasClaimOnceAndOnlyTheMatchingGenerationClosesTheObligation() {
    jdbc.sql("UPDATE push_permission_delivery_state SET generation = 2").update();
    UUID event = UUID.randomUUID();
    UUID serverId = UUID.randomUUID();
    transactions.executeWithoutResult(
        status ->
            changes.record(
                event, serverId, List.of(), List.of("ana"), "member_joined", Instant.now()));

    var one = CompletableFuture.supplyAsync(delivery::claim);
    var two = CompletableFuture.supplyAsync(delivery::claim);
    var results = List.of(one.join(), two.join());
    assertThat(results.stream().filter(result -> result.isPresent())).hasSize(1);
    var claimed = results.stream().flatMap(java.util.Optional::stream).findFirst().orElseThrow();
    var body = new ObjectMapper().readTree(claimed.json());
    assertThat(body.path("membershipRevisions").path("ana").asLong()).isEqualTo(1);
    assertThat(body.path("readerRevision").asLong()).isEqualTo(1);
    assertThat(body.path("generation").asLong()).isEqualTo(2);
    assertThat(delivery.acknowledge(event, 1)).isFalse();
    assertThat(delivery.acknowledge(event, 2)).isTrue();
    delivery.release(claimed, "late error");
    assertThat(delivery.acknowledge(event, 2)).isFalse();
    assertThat(delivery.nextDue()).isEmpty();
  }

  @Test
  void eightDispatchesKeepTheirIdentityAndPersistAnExhaustedObligation() {
    jdbc.sql("UPDATE push_permission_delivery_state SET generation = 2").update();
    UUID event = UUID.randomUUID();
    transactions.executeWithoutResult(
        status ->
            changes.record(
                event,
                UUID.randomUUID(),
                List.of(),
                List.of("ana"),
                "role_assigned",
                Instant.now()));
    int[] delays = {15, 30, 45, 60, 60, 60, 60, 60};
    for (int count = 0; count < delays.length; count++) {
      jdbc.sql("UPDATE push_permission_obligations SET next_attempt_at = clock_timestamp()")
          .update();
      var claim = delivery.claim().orElseThrow();
      assertThat(claim.eventId()).isEqualTo(event);
      assertThat(claim.attempt()).isEqualTo(count + 1);
      assertThat(delivery.nextDue().orElseThrow())
          .isBetween(
              Instant.now().plusSeconds(delays[count] * 60L - 5L),
              Instant.now().plusSeconds(delays[count] * 60L + 5L));
      delivery.release(claim, null);
      assertThat(delivery.claim()).isEmpty();
    }
    jdbc.sql("UPDATE push_permission_obligations SET next_attempt_at = clock_timestamp()").update();
    assertThat(delivery.exhaustDue()).containsExactly(event);
    assertThat(delivery.exhaustDue()).isEmpty();
    assertThat(delivery.acknowledge(event, 2)).isTrue();
  }

  @Test
  void missedWindowRecoversTheSameDateAndTheNextWindowRemainsAtThree() {
    jdbc.sql("UPDATE push_permission_delivery_state SET generation = 2").update();
    var recoveredAtEight =
        new PostgresPushGenerationJobs(
            jdbc, Clock.fixed(Instant.parse("2026-11-25T11:00:00Z"), ZoneOffset.UTC), event -> {});
    transactions.executeWithoutResult(status -> recoveredAtEight.scheduleWindow());
    transactions.executeWithoutResult(status -> recoveredAtEight.scheduleWindow());
    var allocated = recoveredAtEight.claim().orElseThrow();
    assertThat(allocated.key()).isEqualTo("daily:2026-11-25");
    assertThat(recoveredAtEight.claim()).isEmpty();
    transactions.executeWithoutResult(
        status -> recoveredAtEight.receive(allocated.request(), "allocated", 3, 2));
    var activation = recoveredAtEight.claim().orElseThrow();
    assertThat(activation.key()).isEqualTo(allocated.key());
    assertThat(activation.generation()).isEqualTo(3);
    assertThat(changes.generation()).isEqualTo(2);
    transactions.executeWithoutResult(
        status -> recoveredAtEight.receive(activation.request(), "activated", 3, 3));
    assertThat(changes.generation()).isEqualTo(3);

    var nextAtThree =
        new PostgresPushGenerationJobs(
            jdbc, Clock.fixed(Instant.parse("2026-11-26T06:00:00Z"), ZoneOffset.UTC), event -> {});
    transactions.executeWithoutResult(status -> nextAtThree.scheduleWindow());
    assertThat(nextAtThree.claim().orElseThrow().key()).isEqualTo("daily:2026-11-26");
  }

  @Test
  void rejectsOldAcknowledgementsAndRebuildsObligationAtTheAdoptedGeneration() {
    jdbc.sql("UPDATE push_permission_delivery_state SET generation = 2").update();
    UUID event = UUID.randomUUID();
    UUID server = UUID.randomUUID();
    transactions.executeWithoutResult(
        status ->
            changes.record(
                event, server, List.of(), List.of("ana"), "member_joined", Instant.now()));
    var old = delivery.claim().orElseThrow();
    var jobs = new PostgresPushGenerationJobs(jdbc, Clock.systemUTC(), signal -> {});
    transactions.executeWithoutResult(
        status -> {
          jobs.requestSync(event, 2, 3);
          jobs.requestSync(event, 2, 3);
          changes.record(
              UUID.randomUUID(), server, List.of(), List.of("ana"), "member_left", Instant.now());
        });
    var query = jobs.claim().orElseThrow();
    assertThat(query.phase()).isEqualTo("query");
    assertThat(jobs.claim()).isEmpty();
    transactions.executeWithoutResult(status -> jobs.receive(query.request(), "current", 3, 3));
    delivery.release(old, "late failure");
    assertThat(delivery.acknowledge(event, 2)).isFalse();

    var first = delivery.claim().orElseThrow();
    var second = delivery.claim().orElseThrow();
    var reopened = first.eventId().equals(event) ? first : second;
    assertThat(reopened.eventId()).isEqualTo(event);
    assertThat(reopened.attempt()).isEqualTo(2);
    var body = new ObjectMapper().readTree(reopened.json());
    assertThat(body.path("generation").asLong()).isEqualTo(3);
    assertThat(body.path("membershipRevisions").path("ana").asLong()).isEqualTo(2);
    assertThat(delivery.acknowledge(event, 3)).isTrue();
  }

  @Test
  void generationCircuitOpensAfterThreeUnansweredDispatches() {
    var jobs = new PostgresPushGenerationJobs(jdbc, Clock.systemUTC(), signal -> {});
    transactions.executeWithoutResult(status -> jobs.scheduleWindow());
    var expectedDelays = List.of(60, 120, 3600);
    UUID identity = null;
    for (int delay : expectedDelays) {
      jdbc.sql("UPDATE push_permission_generation_jobs SET next_attempt_at = clock_timestamp()")
          .update();
      var attempt = jobs.claim().orElseThrow();
      if (identity == null) identity = attempt.request();
      assertThat(attempt.request()).isEqualTo(identity);
      jobs.release(attempt);
      assertThat(jobs.nextDue().orElseThrow())
          .isBetween(Instant.now().plusSeconds(delay - 5L), Instant.now().plusSeconds(delay + 5L));
      assertThat(jobs.claim()).isEmpty();
    }
  }
}
