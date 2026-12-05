package com.discordia.bis.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.discordia.bis.adapter.out.persistence.repository.*;
import com.discordia.bis.adapter.out.scheduled.validation.OutboxTaskAdmitted;
import com.discordia.bis.application.model.valueObject.TaskClaim;
import com.discordia.bis.application.model.valueObject.TaskKind;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;

class TaskRepositoryAdapterTest {
  private static final PostgresFixture POSTGRES = new PostgresFixture();
  private static JdbcTemplate jdbc;
  private static TaskRepositoryAdapter repository;
  private static TransactionTemplate transaction;
  private static JpaPersistenceFixture persistence;

  @BeforeAll
  static void startPostgres() {
    POSTGRES.start();
    var dataSource =
        new DriverManagerDataSource(
            POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
    Flyway.configure().dataSource(dataSource).load().migrate();
    jdbc = new JdbcTemplate(dataSource);
    persistence = new JpaPersistenceFixture(dataSource);
    transaction = persistence.transaction();
    repository = persistence.bean(TaskRepositoryAdapter.class);
  }

  @AfterAll
  static void stopPostgres() {
    if (persistence != null) persistence.close();
    POSTGRES.stop();
  }

  @BeforeEach
  void clearOwnedTestTasks() {
    jdbc.update("DELETE FROM worker_task");
    jdbc.update("UPDATE worker_dispatch_recovery SET next_scan_at = '-infinity'");
  }

  @Test
  void targetedClaimAndRecoveryWindowExcludeOtherWorkAndHoldTheLease() {
    var due = Instant.parse("2000-01-01T00:00:00Z");
    var future = Instant.parse("2100-01-01T00:00:00Z");
    var lease = Duration.ofMinutes(2);
    var kind = TaskKind.PUBLISH_OUTBOX;
    repository.enqueueTask("outbox:target", kind, "{}", due);
    repository.enqueueTask("outbox:recover", kind, "{}", due);
    repository.enqueueTask("outbox:future", kind, "{}", future);
    repository.enqueueTask("delete:other", TaskKind.DELETE, "{}", due);

    var taskId =
        jdbc.queryForObject(
            "SELECT task_id FROM worker_task WHERE task_key = 'outbox:target'", UUID.class);
    assertThat(repository.claimTask(taskId, TaskKind.DELETE, "A", lease)).isEmpty();
    var claim = repository.claimTask(taskId, kind, "A", lease).orElseThrow();
    assertThat(claim.taskId()).isEqualTo(taskId);
    assertThat(repository.claimTask(taskId, kind, "B", lease)).isEmpty();

    var cutoff = repository.startDispatchRecovery(kind).orElseThrow();
    assertThat(repository.startDispatchRecovery(kind)).isEmpty();
    var recovered = repository.claimRecoveryTask(kind, cutoff, "B", lease).orElseThrow();
    assertThat(recovered.taskId()).isNotEqualTo(taskId);
    assertThat(repository.markTaskCompleted(recovered.taskId(), recovered.token())).isTrue();
    assertThat(repository.claimRecoveryTask(kind, cutoff, "B", lease)).isEmpty();
  }

  @Test
  void outboxWakeIsVisibleOnlyAfterTheOuterCommit() {
    var wakes = new ArrayList<OutboxTaskAdmitted>();
    var due = Instant.parse("2000-01-01T00:00:00Z");
    persistence.onOutboxCommit(wakes::add);
    transaction.executeWithoutResult(
        status -> {
          repository.enqueueTask("outbox:rollback", TaskKind.PUBLISH_OUTBOX, "{}", due);
          assertThat(wakes).isEmpty();
          status.setRollbackOnly();
        });
    assertThat(wakes).isEmpty();
    transaction.executeWithoutResult(
        status -> {
          repository.enqueueTask("outbox:commit", TaskKind.PUBLISH_OUTBOX, "{}", due);
          assertThat(wakes).isEmpty();
        });
    assertThat(wakes).hasSize(1);
    assertThat(repository.getById(wakes.getFirst().taskId())).isPresent();
  }

  @Test
  void enqueueDeduplicatesEquivalentJsonAndRejectsConflictingIdentity() {
    var date = Instant.now();
    assertThat(repository.enqueueTask("delete:one", TaskKind.DELETE, "{\"a\":1,\"b\":2}", date))
        .isTrue();
    assertThat(repository.enqueueTask("delete:one", TaskKind.DELETE, "{\"b\":2,\"a\":1}", date))
        .isFalse();
    assertThatThrownBy(
            () -> repository.enqueueTask("delete:one", TaskKind.DELETE, "{\"a\":3}", date))
        .isInstanceOf(IllegalStateException.class);
    assertThat(countTasks()).isEqualTo(1);
  }

  @Test
  void timestampsUsePostgresMicrosecondsForPersistenceAndIdempotency() {
    var nanos = Instant.parse("2000-01-01T00:00:00.123456789Z");
    assertThat(repository.enqueueTask("precision", TaskKind.DELETE, "{}", nanos)).isTrue();
    assertThat(
            repository.enqueueTask(
                "precision",
                TaskKind.DELETE,
                "{}",
                Instant.parse("2000-01-01T00:00:00.123456999Z")))
        .isFalse();
    var stored =
        jdbc.queryForObject("SELECT scheduled_at FROM worker_task", java.sql.Timestamp.class);
    assert stored != null;
    assertThat(stored.toInstant()).isEqualTo(Instant.parse("2000-01-01T00:00:00.123456Z"));
    assertThatThrownBy(
            () ->
                repository.enqueueTask(
                    "precision",
                    TaskKind.DELETE,
                    "{}",
                    Instant.parse("2000-01-01T00:00:00.123457Z")))
        .isInstanceOf(IllegalStateException.class);
    assertThat(claim("A", 1).getFirst().leaseUntil().getNano() % 1000).isZero();
  }

  @Test
  void respectsNotBeforeAndSupportedKinds() {
    enqueue("future", TaskKind.DELETE, Instant.parse("3000-01-01T00:00:00Z"));
    enqueue("other", TaskKind.PUBLISH_OUTBOX, Instant.parse("2000-01-01T00:00:00Z"));
    assertThat(claim("A", 8)).isEmpty();
    assertThat(repository.claimTasksWithKind(Set.of(), 8, "A", Duration.ofMinutes(2))).isEmpty();
    enqueue("due", TaskKind.DELETE, Instant.parse("2000-01-01T00:00:00Z"));
    assertThat(claim("A", 8)).hasSize(1).allMatch(task -> task.kind() == TaskKind.DELETE);
  }

  @Test
  void concurrentWorkersReceiveDisjointBatches() throws Exception {
    for (int i = 0; i < 16; i++) {
      enqueue("delete:" + i, TaskKind.DELETE, Instant.parse("2000-01-01T00:00:00Z"));
    }
    var start = new CountDownLatch(1);
    try (var executor = Executors.newFixedThreadPool(2)) {
      var a =
          executor.submit(
              () -> {
                start.await();
                return claim("A", 8);
              });
      var b =
          executor.submit(
              () -> {
                start.await();
                return claim("B", 8);
              });
      start.countDown();
      var tasksA = a.get(10, TimeUnit.SECONDS);
      var tasksB = b.get(10, TimeUnit.SECONDS);
      assertThat(tasksA).hasSize(8);
      assertThat(tasksB).hasSize(8);
      assertThat(tasksA.stream().map(TaskClaim::taskId).toList())
          .doesNotContainAnyElementsOf(tasksB.stream().map(TaskClaim::taskId).toList());
      assertThat(claim("C", 8)).isEmpty();
    }
  }

  @Test
  void skipsRowsLockedByAnotherTransaction() throws Exception {
    enqueue("locked", TaskKind.DELETE, Instant.parse("2000-01-01T00:00:00Z"));
    var held = new CountDownLatch(1);
    var release = new CountDownLatch(1);
    try (var executor = Executors.newSingleThreadExecutor()) {
      var locking =
          executor.submit(
              () ->
                  transaction.execute(
                      status -> {
                        jdbc.queryForList("SELECT task_id FROM worker_task FOR UPDATE");
                        held.countDown();
                        try {
                          if (!release.await(10, TimeUnit.SECONDS)) {
                            throw new IllegalStateException("Test lock timed out");
                          }
                        } catch (InterruptedException error) {
                          Thread.currentThread().interrupt();
                          throw new IllegalStateException(error);
                        }
                        return true;
                      }));
      try {
        assertThat(held.await(10, TimeUnit.SECONDS)).isTrue();
        assertThat(claim("B", 8)).isEmpty();
      } finally {
        release.countDown();
      }
      assertThat(locking.get(10, TimeUnit.SECONDS)).isTrue();
      assertThat(claim("B", 8)).hasSize(1);
    }
  }

  @Test
  void expiredClaimCanBeRecoveredWithoutAllowingStaleCompletion() {
    enqueue("one", TaskKind.DELETE, Instant.parse("2000-01-01T00:00:00Z"));
    var old = claim("A", 1).getFirst();
    jdbc.update("UPDATE worker_task SET lease_until = CURRENT_TIMESTAMP - INTERVAL '1 second'");
    assertThat(repository.markTaskCompleted(old.taskId(), old.token())).isFalse();
    assertThat(
            repository.extendTokenDurationForTask(old.taskId(), old.token(), Duration.ofMinutes(2)))
        .isFalse();
    var recovered = claim("B", 1).getFirst();
    assertThat(recovered.taskId()).isEqualTo(old.taskId());
    assertThat(recovered.token()).isNotEqualTo(old.token());
    assertThat(repository.markTaskCompleted(old.taskId(), old.token())).isFalse();
    assertThat(repository.recordFailure(old.taskId(), old.token())).isFalse();
    assertThat(repository.markTaskCompleted(recovered.taskId(), recovered.token())).isTrue();
    assertThat(repository.markTaskCompleted(recovered.taskId(), recovered.token())).isFalse();
    assertThat(claim("C", 1)).isEmpty();
  }

  @Test
  void renewalKeepsCurrentOwnershipAndRejectsDifferentToken() {
    enqueue("one", TaskKind.DELETE, Instant.parse("2000-01-01T00:00:00Z"));
    var task = claim("A", 1).getFirst();
    assertThat(
            repository.extendTokenDurationForTask(
                task.taskId(), UUID.randomUUID(), Duration.ofMinutes(5)))
        .isFalse();
    assertThat(
            repository.extendTokenDurationForTask(
                task.taskId(), task.token(), Duration.ofMinutes(5)))
        .isTrue();
    var until =
        jdbc.queryForObject("SELECT lease_until FROM worker_task", java.sql.Timestamp.class);
    assert until != null;
    assertThat(until.toInstant()).isAfter(task.leaseUntil());
  }

  @Test
  void retriesUseBackoffAndStopAfterFiveFailuresWithoutDeletingHistory() {
    enqueue("one", TaskKind.DELETE, Instant.parse("2000-01-01T00:00:00Z"));
    for (int attempt = 0; attempt < 5; attempt++) {
      var task = claim("A", 1).getFirst();
      assertThat(repository.recordFailure(task.taskId(), task.token())).isTrue();
      assertThat(jdbc.queryForObject("SELECT technical_failures FROM worker_task", Integer.class))
          .isEqualTo(attempt + 1);
      assertThat(
              jdbc.queryForObject(
                  "SELECT EXTRACT(EPOCH FROM next_attempt_at - last_failure_at) FROM worker_task",
                  Double.class))
          .isEqualTo(10.0 * Math.pow(2, attempt));
      // Verify due-time exclusion independently of host pauses longer than the 10s backoff.
      jdbc.update("UPDATE worker_task SET next_attempt_at = CURRENT_TIMESTAMP + INTERVAL '1 day'");
      assertThat(claim("B", 1)).isEmpty();
      jdbc.update(
          "UPDATE worker_task SET next_attempt_at = CURRENT_TIMESTAMP - INTERVAL '1 second'");
    }
    assertThat(jdbc.queryForObject("SELECT state FROM worker_task", String.class))
        .isEqualTo("EXHAUSTED");
    assertThat(claim("B", 1)).isEmpty();
    assertThat(countTasks()).isEqualTo(1);
  }

  @Test
  void admissionParticipatesInOuterTransactionRollback() {
    transaction.executeWithoutResult(
        status -> {
          enqueue("one", TaskKind.DELETE, Instant.now());
          status.setRollbackOnly();
        });
    assertThat(countTasks()).isZero();
  }

  @Test
  void invalidParametersNeverCreateOrClaimTasks() {
    assertThatThrownBy(() -> repository.enqueueTask(" ", TaskKind.DELETE, "{}", Instant.now()))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(
            () ->
                repository.claimTasksWithKind(
                    Set.of(TaskKind.DELETE), 0, "A", Duration.ofSeconds(1)))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(
            () ->
                repository.claimTasksWithKind(
                    Set.of(TaskKind.DELETE), 1, " ", Duration.ofSeconds(1)))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(
            () -> repository.claimTasksWithKind(Set.of(TaskKind.DELETE), 1, "A", Duration.ZERO))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(
            () ->
                repository.claimTasksWithKind(
                    Set.of(TaskKind.DELETE), 1, "A", Duration.ofSeconds(-1)))
        .isInstanceOf(IllegalArgumentException.class);
    assertThat(countTasks()).isZero();
  }

  private void enqueue(String key, TaskKind kind, Instant when) {
    repository.enqueueTask(key, kind, "{}", when);
  }

  private java.util.List<TaskClaim> claim(String owner, int capacity) {
    return repository.claimTasksWithKind(
        Set.of(TaskKind.DELETE), capacity, owner, Duration.ofMinutes(2));
  }

  private int countTasks() {
    Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM worker_task", Integer.class);
    assert count != null;
    return count;
  }
}
