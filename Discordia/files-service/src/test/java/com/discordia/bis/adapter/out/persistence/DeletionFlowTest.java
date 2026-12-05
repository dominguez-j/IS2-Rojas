package com.discordia.bis.adapter.out.persistence;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.discordia.bis.adapter.out.persistence.repository.*;
import com.discordia.bis.adapter.out.scheduled.BrokerTaskAdmitted;
import com.discordia.bis.application.command.deletion.recoverDeletions.RecoverDeletionsHandler;
import com.discordia.bis.application.command.validation.recordPromotion.RecordPromotion;
import com.discordia.bis.application.exception.MessageConflict;
import com.discordia.bis.application.model.valueObject.BrokerTaskFlow;
import com.discordia.bis.application.model.valueObject.DeletionRequest;
import com.discordia.bis.application.model.valueObject.RecoveryTaskTiming;
import com.discordia.bis.application.model.valueObject.TaskClaim;
import com.discordia.bis.application.port.in.ImageDeletionApplicationService;
import com.discordia.bis.application.port.in.OutboxPublicationApplicationService;
import com.discordia.bis.application.port.out.*;
import com.discordia.bis.application.result.DeletionResult;
import com.discordia.bis.application.usecase.deletion.admitKnownReconciliation.AdmitKnownReconciliationUseCaseImpl;
import com.discordia.bis.application.usecase.deletion.dispatchEmojiDeletion.EmojiDeletionTaskDispatch;
import com.discordia.bis.application.usecase.deletion.dispatchReconciliation.ReconciliationTaskDispatch;
import com.discordia.bis.application.usecase.deletion.executeDeletion.ExecuteDeletionUseCase;
import com.discordia.bis.application.usecase.deletion.recoverReconciliation.ScheduleReconciliationRecoveryUseCaseImpl;
import com.discordia.bis.application.usecase.task.dispatchBrokerTask.RecoveryDispatchLog;
import com.discordia.bis.application.usecase.validation.recordPromotion.RecordPromotionUseCaseImpl;
import com.discordia.bis.domain.model.valueObject.ObjectVersion;
import com.discordia.bis.domain.model.valueObject.UploadKind;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

class DeletionFlowTest {
  private static final PostgresFixture POSTGRES = new PostgresFixture();
  private static JdbcTemplate jdbc;
  private static PersistenceStore store;
  private static JpaPersistenceFixture persistence;
  private static PlatformTransactionManager manager;
  private TaskRepositoryAdapter tasks;
  private DeletionStorage storage;
  private ImageDeletionApplicationService application;
  private DeletionRequest request;

  @BeforeAll
  static void start() {
    POSTGRES.start();
    var ds =
        new DriverManagerDataSource(
            POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
    Flyway.configure().dataSource(ds).load().migrate();
    jdbc = new JdbcTemplate(ds);
    persistence = new JpaPersistenceFixture(ds);
    store = persistence.store();
    manager = persistence.manager();
  }

  @AfterAll
  static void stop() {
    if (persistence != null) persistence.close();
    POSTGRES.stop();
  }

  @BeforeEach
  void setup() {
    jdbc.execute(
        "TRUNCATE thumbnail_generation, worker_task, outbox, inbox, deletion_delivery, deletion_request, promotion, upload_control");
    var tx = new TransactionTemplate(manager);
    tasks = persistence.bean(TaskRepositoryAdapter.class);
    storage = persistence.bean(DeletionStorage.class);
    reset(storage, persistence.bean(WorkflowLog.class));
    application = persistence.bean(ImageDeletionApplicationService.class);

    var upload = UUID.randomUUID();
    request =
        new DeletionRequest(
            UUID.randomUUID(),
            UUID.randomUUID(),
            1,
            upload,
            "REMOVED",
            jdbc.queryForObject(
                "SELECT statement_timestamp() - INTERVAL '1 day'",
                (rs, row) -> rs.getTimestamp(1).toInstant()),
            UploadKind.AVATAR);
  }

  @Test
  void removingMarkerGenerationPreservesExistingObligations() {
    var migrationDataSource =
        new DriverManagerDataSource(
            POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
    String schema = "marker_generation_migration";
    Flyway.configure()
        .dataSource(migrationDataSource)
        .schemas(schema)
        .defaultSchema(schema)
        .target("4")
        .load()
        .migrate();
    var migrationJdbc = new JdbcTemplate(migrationDataSource);
    UUID uploadId = UUID.randomUUID();
    migrationJdbc.update(
        "INSERT INTO "
            + schema
            + ".upload_control(upload_id,deletion_requested_at) VALUES (?,statement_timestamp())",
        uploadId);
    for (boolean completed : List.of(true, false)) {
      migrationJdbc.update(
          "INSERT INTO "
              + schema
              + ".deletion_request(deletion_id,upload_id,latest_request_no,not_before,scope,locations,state,completed_at,reason,fence_generation) "
              + "VALUES (?,?,1,statement_timestamp(),'[]','[]',?,CASE WHEN ? THEN statement_timestamp() ELSE NULL END,'REMOVED',?)",
          UUID.randomUUID(),
          uploadId,
          completed ? "COMPLETED" : "ACTIVE",
          completed,
          completed ? 900L : null);
    }
    String survivingColumns =
        """
        SELECT deletion_id,upload_id,latest_request_no,not_before,scope,locations,state,completed_at,reason
        FROM marker_generation_migration.deletion_request ORDER BY deletion_id
        """;
    var originalObligations = migrationJdbc.queryForList(survivingColumns);

    Flyway.configure()
        .dataSource(migrationDataSource)
        .schemas(schema)
        .defaultSchema(schema)
        .load()
        .migrate();

    assertThat(migrationJdbc.queryForList(survivingColumns)).isEqualTo(originalObligations);
    assertThat(
            migrationJdbc.queryForObject(
                "SELECT count(*) FROM information_schema.columns WHERE table_schema=? AND table_name='deletion_request' AND column_name='fence_generation'",
                Integer.class,
                schema))
        .isZero();
  }

  @Test
  void admissionIsDurableAndDeduplicatedWithoutDoingGcsWork() {
    assertThat(application.admit(request).accepted()).isTrue();
    assertThat(application.admit(request).accepted()).isFalse();
    assertThat(count("inbox")).isEqualTo(1);
    assertThat(
            jdbc.queryForObject("SELECT source_bucket IS NULL FROM upload_control", Boolean.class))
        .isTrue();
    assertThat(
            jdbc.queryForObject(
                "SELECT jsonb_array_length(locations) FROM deletion_request", Integer.class))
        .isEqualTo(3);
    assertThat(count("worker_task")).isEqualTo(1);
    assertThat(
            jdbc.queryForObject(
                "SELECT deletion_requested_at IS NOT NULL FROM upload_control", Boolean.class))
        .isTrue();
    verifyNoInteractions(storage);
  }

  @Test
  void avatarDispatchSeparatesModesAndRecoversAfterAnExpiredLeaseEvenWithConfirm() {
    var lease = Duration.ofMinutes(2);
    application.admit(request);
    application.admit(
        new DeletionRequest(
            UUID.randomUUID(),
            UUID.randomUUID(),
            1,
            UUID.randomUUID(),
            "REMOVED",
            request.notBefore(),
            UploadKind.EMOJI));
    UUID id = jdbc.queryForObject("SELECT task_id FROM avatar_deletion_dispatch", UUID.class);
    var first =
        tasks.claimBrokerTask(BrokerTaskFlow.AVATAR_DELETE, id, "replica-a", lease).orElseThrow();
    assertThat(tasks.claimBrokerTask(BrokerTaskFlow.AVATAR_DELETE, id, "replica-b", lease))
        .isEmpty();
    assertThat(tasks.pendingDelay(BrokerTaskFlow.AVATAR_DELETE, id))
        .hasValueSatisfying(delay -> assertThat(delay).isPositive());
    tasks.confirmBrokerTaskDispatch(id);
    jdbc.update(
        "UPDATE worker_task SET lease_until = statement_timestamp() - interval '1 second' WHERE task_id = ?",
        id);
    jdbc.update(
        "UPDATE worker_dispatch_recovery SET next_scan_at = '-infinity' WHERE kind = 'AVATAR_DELETE'");
    var cutoff = tasks.startBrokerTaskRecovery(BrokerTaskFlow.AVATAR_DELETE).orElseThrow();
    assertThat(tasks.startBrokerTaskRecovery(BrokerTaskFlow.AVATAR_DELETE)).isEmpty();
    assertThat(
            tasks.brokerTaskRecoveryPage(
                BrokerTaskFlow.AVATAR_DELETE, cutoff, java.util.Optional.empty()))
        .extracting(RecoveryTaskTiming::taskId)
        .containsExactly(id);
    var recovered =
        tasks.claimBrokerTask(BrokerTaskFlow.AVATAR_DELETE, id, "replica-b", lease).orElseThrow();
    assertThat(recovered.token()).isNotEqualTo(first.token());
    assertThat(application.delete(recovered)).isEqualTo(DeletionResult.COMPLETED);
    assertThat(tasks.pendingDelay(BrokerTaskFlow.AVATAR_DELETE, id)).isEmpty();
    assertThat(tasks.claimBrokerTask(BrokerTaskFlow.AVATAR_DELETE, id, "replica-a", lease))
        .isEmpty();
    assertThat(count("outbox")).isEqualTo(1);
    assertThat(
            jdbc.queryForObject(
                "SELECT technical_failures FROM worker_task WHERE task_id = ?", Integer.class, id))
        .isZero();
  }

  @Test
  void avatarAdmissionWakesOnlyAfterCommitAndFutureWorkRemainsRecoverable() {
    var wakes = new ArrayList<UUID>();
    var listener = persistence.onBrokerTaskCommit(event -> wakes.add(event.taskId()));
    var tx = persistence.transaction();
    var future = request.toBuilder().notBefore(Instant.now().plusSeconds(3600)).build();
    try {
      tx.executeWithoutResult(
          status -> {
            application.admit(future);
            assertThat(wakes).isEmpty();
            status.setRollbackOnly();
          });
      assertThat(wakes).isEmpty();
      tx.executeWithoutResult(
          status -> {
            application.admit(future);
            assertThat(wakes).isEmpty();
          });
      assertThat(wakes).hasSize(1);
      UUID id = wakes.getFirst();
      assertThat(
              tasks.claimBrokerTask(
                  BrokerTaskFlow.AVATAR_DELETE, id, "consumer", Duration.ofMinutes(2)))
          .isEmpty();
      assertThat(tasks.pendingDelay(BrokerTaskFlow.AVATAR_DELETE, id))
          .hasValueSatisfying(delay -> assertThat(delay).isPositive());
      jdbc.update(
          "UPDATE worker_dispatch_recovery SET next_scan_at = '-infinity' WHERE kind = 'AVATAR_DELETE'");
      var cutoff = tasks.startBrokerTaskRecovery(BrokerTaskFlow.AVATAR_DELETE).orElseThrow();
      assertThat(
              tasks.brokerTaskRecoveryPage(
                  BrokerTaskFlow.AVATAR_DELETE, cutoff, java.util.Optional.empty()))
          .extracting(RecoveryTaskTiming::taskId)
          .containsExactly(id);
      tasks.confirmBrokerTaskDispatch(id);
      assertThat(
              tasks.brokerTaskRecoveryPage(
                  BrokerTaskFlow.AVATAR_DELETE, cutoff, java.util.Optional.empty()))
          .isEmpty();
    } finally {
      persistence.removeListener(listener);
    }
  }

  @Test
  void futureDeletionDoesNotOccupyAWorkerOrConsumeAnAttempt() {
    request = request.toBuilder().notBefore(Instant.now().plusSeconds(3600)).build();
    application.admit(request);
    assertThat(
            application
                .claimAvailable(
                    new com.discordia
                        .bis
                        .application
                        .command
                        .deletion
                        .claimDeletionTasks
                        .ClaimDeletionTasks(10, "worker", Duration.ofMinutes(2)))
                .claims())
        .isEmpty();
    assertThat(jdbc.queryForObject("SELECT technical_failures FROM worker_task", Integer.class))
        .isZero();
  }

  @Test
  void successfulDeletionCommitsConfirmationAndTaskTogetherAndReplaysStableResult() {
    application.admit(request);
    assertThat(application.delete(claim())).isEqualTo(DeletionResult.COMPLETED);
    String payload = jdbc.queryForObject("SELECT payload::text FROM outbox", String.class);
    assertThat(payload).contains("AvatarObjectsDeletionCompleted.v2");
    assertThat(
            jdbc.queryForObject(
                "SELECT completed_at IS NOT NULL FROM deletion_request", Boolean.class))
        .isTrue();
    assertThat(jdbc.queryForObject("SELECT state FROM inbox", String.class)).isEqualTo("COMPLETED");
    var next = request.toBuilder().eventId(UUID.randomUUID()).requestNo(2).build();
    application.admit(next);
    assertThat(count("outbox")).isEqualTo(1);
    assertThat(jdbc.queryForObject("SELECT payload::text FROM outbox", String.class))
        .isEqualTo(payload);
    verify(storage, times(1)).fence(any());
  }

  @Test
  void emojiDeletionCleansOnlyItsOwnKeysAndConfirmsWithTheEmojiContract() {
    request = request.toBuilder().kind(UploadKind.EMOJI).build();
    var id = request.uploadId();
    var flow = BrokerTaskFlow.EMOJI_DELETE;
    var wakes = new ArrayList<BrokerTaskAdmitted>();
    var listener = persistence.onBrokerTaskCommit(wakes::add);
    try {
      persistence
          .transaction()
          .executeWithoutResult(
              status -> {
                application.admit(request);
                assertThat(wakes).isEmpty();
                status.setRollbackOnly();
              });
      assertThat(wakes).isEmpty();
      assertThat(application.admit(request).accepted()).isTrue();
      assertThat(application.admit(request).accepted()).isFalse();
      assertThat(wakes).hasSize(1);
    } finally {
      persistence.removeListener(listener);
    }
    var wake = wakes.getFirst();
    assertThat(wake.flow()).isEqualTo(flow);
    assertThat(jdbc.queryForObject("SELECT upload_kind FROM deletion_request", String.class))
        .isEqualTo("EMOJI");
    String locations =
        jdbc.queryForObject("SELECT locations::text FROM deletion_request", String.class);
    assertThat(locations)
        .contains("\"pending/emojis/" + id + "\"", "\"emojis/" + id + "\"")
        .doesNotContain("avatars/", "thumbnails/");

    UUID taskId = wake.taskId();
    var lease = Duration.ofMinutes(2);
    assertThat(tasks.claimBrokerTask(BrokerTaskFlow.AVATAR_DELETE, taskId, "wrong-flow", lease))
        .isEmpty();
    var stale = tasks.claimBrokerTask(flow, taskId, "old-worker", lease).orElseThrow();
    tasks.confirmBrokerTaskDispatch(taskId);
    jdbc.update(
        """
        UPDATE worker_task SET lease_until = statement_timestamp() - interval '16 minutes',
          created_at = statement_timestamp() - interval '20 minutes' WHERE task_id = ?
        """,
        taskId);
    jdbc.update(
        "UPDATE worker_dispatch_recovery SET next_scan_at = '-infinity' WHERE kind = 'EMOJI_DELETE'");

    var scheduler = mock(PeriodicScheduler.class);
    var publisher = mock(BrokerTaskSignalPublisher.class);
    var executor = mock(TaskExecutor.class);
    var capacity = mock(TaskExecutor.Capacity.class);
    when(executor.reserve()).thenReturn(capacity);
    when(capacity.size()).thenReturn(1);
    doAnswer(
            call -> {
              call.getArgument(0, Runnable.class).run();
              return null;
            })
        .when(capacity)
        .execute(any());
    var config = mock(ConfigVault.class);
    when(config.deletionLease()).thenReturn(lease);
    var dispatch =
        new EmojiDeletionTaskDispatch(
            tasks,
            publisher,
            persistence.bean(ExecuteDeletionUseCase.class),
            scheduler,
            executor,
            config);
    dispatch.getRecovery().handle();
    var callback = ArgumentCaptor.<Supplier<BooleanSupplier>>captor();
    verify(scheduler).scheduleRecovery(eq(executor), callback.capture());
    var logger = (Logger) LoggerFactory.getLogger(RecoveryDispatchLog.class);
    var logs = new ListAppender<ILoggingEvent>();
    logs.start();
    logger.addAppender(logs);
    try {
      doAnswer(
              call -> {
                assertThat(logs.list).isEmpty();
                return null;
              })
          .when(publisher)
          .publishTaskSignal(flow, taskId, Duration.ZERO);
      assertThat(callback.getValue().get().getAsBoolean()).isTrue();
      assertThat(logs.list)
          .singleElement()
          .satisfies(
              event ->
                  assertThat(event.getKeyValuePairs())
                      .anyMatch(pair -> pair.key.equals("task_id") && pair.value.equals(taskId)));
    } finally {
      logger.detachAppender(logs);
      logs.stop();
    }
    verify(publisher).publishTaskSignal(flow, taskId, Duration.ZERO);
    assertThat(tasks.startBrokerTaskRecovery(flow)).isEmpty();
    assertThat(tasks.markTaskCompleted(taskId, stale.token())).isFalse();
    verifyNoInteractions(storage);

    dispatch.getExecution().handle(taskId);
    dispatch.getExecution().handle(taskId);
    assertThat(tasks.pendingDelay(flow, taskId)).isEmpty();
    verify(storage).fence(any());
    verify(storage).deleteAuthorizedVersions(any());
    verifyNoMoreInteractions(publisher);

    var outbox =
        jdbc.queryForMap(
            "SELECT event_type, exchange_name, routing_key, payload::text AS payload FROM outbox");
    assertThat(outbox.get("event_type")).isEqualTo("EmojiObjectsDeletionCompleted.v1");
    assertThat(outbox.get("exchange_name")).isEqualTo("emoji.events");
    assertThat(outbox.get("routing_key")).isEqualTo("emoji.deleted.v1");
    assertThat((String) outbox.get("payload")).contains("EmojiObjectsDeletionCompleted.v1");
    var eventPublisher = persistence.bean(EventPublisher.class);
    reset(eventPublisher);
    var publication = persistence.bean(OutboxPublicationApplicationService.class);
    var claim = publication.claimAvailable(1, "publisher", lease).claims().getFirst();
    assertThat(publication.publish(claim).confirmed()).isTrue();
    verify(eventPublisher)
        .publish(
            argThat(
                event ->
                    "emoji.events".equals(event.exchange())
                        && "emoji.deleted.v1".equals(event.routingKey())));
  }

  @Test
  void deletionCannotChangeKindNorReachAnUploadOfAnotherKind() {
    application.admit(request);
    assertThatThrownBy(
            () ->
                application.admit(
                    request.toBuilder()
                        .eventId(UUID.randomUUID())
                        .requestNo(2)
                        .kind(UploadKind.EMOJI)
                        .build()))
        .isInstanceOf(MessageConflict.class);

    var avatar = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO upload_control(upload_id, source_bucket, source_object, source_generation) VALUES (?,?,?,1)",
        avatar,
        "pending-bucket",
        "pending/" + avatar);
    var emojiForAvatar =
        request.toBuilder()
            .eventId(UUID.randomUUID())
            .deletionId(UUID.randomUUID())
            .uploadId(avatar)
            .kind(UploadKind.EMOJI)
            .build();
    assertThatThrownBy(() -> application.admit(emojiForAvatar)).isInstanceOf(MessageConflict.class);
    assertThat(count("deletion_request")).isEqualTo(1);
  }

  @Test
  void activeRequestsCoalesceAndChangedScopeOrIdentityIsRejected() {
    application.admit(request);
    assertThat(
            application
                .admit(request.toBuilder().eventId(UUID.randomUUID()).requestNo(2).build())
                .accepted())
        .isTrue();
    assertThat(count("worker_task")).isEqualTo(1);
    assertThatThrownBy(() -> application.admit(request.toBuilder().reason("OTHER").build()))
        .isInstanceOf(MessageConflict.class);
    assertThatThrownBy(
            () -> application.admit(request.toBuilder().deletionId(UUID.randomUUID()).build()))
        .isInstanceOf(MessageConflict.class);
    assertThat(count("deletion_delivery")).isEqualTo(2);
  }

  @Test
  void concurrentAdmissionHasOneTaskAndOneReceipt() throws Exception {
    try (var executor = Executors.newFixedThreadPool(8)) {
      var barrier = new CyclicBarrier(8);
      List<Future<Boolean>> futures = new ArrayList<>();
      for (int i = 0; i < 8; i++)
        futures.add(
            executor.submit(
                () -> {
                  barrier.await(10, TimeUnit.SECONDS);
                  return application.admit(request).accepted();
                }));
      long accepted = 0;
      for (var future : futures) if (future.get(15, TimeUnit.SECONDS)) accepted++;
      assertThat(accepted).isEqualTo(1);
      assertThat(count("worker_task")).isEqualTo(1);
    }
  }

  @Test
  void admissionRollsBackTechnicalConstraintFailureWithoutClassifyingItAsMessageConflict() {
    jdbc.execute("ALTER TABLE inbox ADD CONSTRAINT admission_test_failure CHECK (false)");
    try {
      assertThatThrownBy(() -> application.admit(request).accepted())
          .isInstanceOf(com.discordia.bis.application.exception.PersistenceFailure.class)
          .isNotInstanceOf(MessageConflict.class);
      assertThat(count("upload_control")).isZero();
      assertThat(count("deletion_request")).isZero();
      assertThat(count("deletion_delivery")).isZero();
      assertThat(count("worker_task")).isZero();
    } finally {
      jdbc.execute("ALTER TABLE inbox DROP CONSTRAINT admission_test_failure");
    }
  }

  @Test
  void instancesClaimDisjointTasksAndExpiredLeaseRejectsStaleCompletion() {
    application.admit(request);
    var first = claim();
    assertThat(
            application
                .claimAvailable(
                    new com.discordia
                        .bis
                        .application
                        .command
                        .deletion
                        .claimDeletionTasks
                        .ClaimDeletionTasks(2, "other", Duration.ofMinutes(2)))
                .claims())
        .isEmpty();
    expire(first);
    var recovered = claim();
    assertThat(complete(first)).isFalse();
    assertThat(complete(recovered)).isTrue();
    assertThat(count("outbox")).isEqualTo(1);
  }

  @Test
  void partialGcsFailureKeepsWorkDurableAndRetryFinishes() {
    application.admit(request);
    doThrow(new IllegalStateException("safe"))
        .doNothing()
        .when(storage)
        .deleteAuthorizedVersions(any());
    assertThat(application.delete(claim())).isEqualTo(DeletionResult.RETRY);
    assertThat(count("outbox")).isZero();
    due();
    assertThat(application.delete(claim())).isEqualTo(DeletionResult.COMPLETED);
    verify(storage, times(2)).fence(any());
  }

  @Test
  void fiveFailuresExhaustCycleAndNewRequestStartsAnotherWithoutErasingHistory() {
    application.admit(request);
    doThrow(new IllegalStateException("safe")).when(storage).deleteAuthorizedVersions(any());
    for (int i = 0; i < 5; i++) {
      assertThat(application.delete(claim())).isEqualTo(DeletionResult.RETRY);
      due();
    }
    assertThat(jdbc.queryForObject("SELECT state FROM deletion_request", String.class))
        .isEqualTo("EXHAUSTED");
    assertThat(application.recover(100)).isZero();
    assertThat(application.admit(request).accepted()).isFalse();
    assertThat(count("outbox")).isZero();
    application.admit(request.toBuilder().eventId(UUID.randomUUID()).requestNo(2).build());
    assertThat(count("worker_task")).isEqualTo(2);
    assertThat(
            jdbc.queryForObject(
                "SELECT technical_failures FROM worker_task WHERE state = 'EXHAUSTED'",
                Integer.class))
        .isEqualTo(5);
    doNothing().when(storage).deleteAuthorizedVersions(any());
    assertThat(application.delete(claim())).isEqualTo(DeletionResult.COMPLETED);
  }

  @Test
  void completionRollsBackIfConfirmationCannotBeStored() {
    application.admit(request);
    TaskClaim claim = claim();
    jdbc.execute("ALTER TABLE outbox ADD CONSTRAINT deletion_test_failure CHECK (false)");
    try {
      assertThatThrownBy(() -> complete(claim)).isInstanceOf(RuntimeException.class);
      assertThat(jdbc.queryForObject("SELECT state FROM worker_task", String.class))
          .isEqualTo("RUNNING");
      assertThat(jdbc.queryForObject("SELECT state FROM deletion_request", String.class))
          .isEqualTo("ACTIVE");
      assertThat(count("outbox")).isZero();
    } finally {
      jdbc.execute("ALTER TABLE outbox DROP CONSTRAINT deletion_test_failure");
    }
  }

  @Test
  void crashAfterFenceIsRecoveredWithoutChangingTaskIdentity() {
    application.admit(request);
    TaskClaim lost = claim();
    storage.fence(find(lost).orElseThrow());
    expire(lost);
    assertThat(application.delete(claim())).isEqualTo(DeletionResult.COMPLETED);
    assertThat(count("outbox")).isEqualTo(1);
    assertThat(count("deletion_request")).isEqualTo(1);
  }

  @Test
  void reconciliationRecoversMissingWorkAndReplaysAfterAnUnrecordedStorageEffect() {
    application.admit(request);
    jdbc.execute("DELETE FROM worker_task");
    jdbc.update(
        "UPDATE worker_dispatch_recovery SET next_scan_at = '-infinity' WHERE kind IN ('MISSING_RECONCILIATION', 'RECONCILE')");
    var scheduler = mock(PeriodicScheduler.class);
    var publisher = mock(BrokerTaskSignalPublisher.class);
    var executor = mock(TaskExecutor.class);
    var capacity = mock(TaskExecutor.Capacity.class);
    when(executor.reserve()).thenReturn(capacity);
    when(capacity.size()).thenReturn(1);
    doAnswer(
            call -> {
              call.getArgument(0, Runnable.class).run();
              return null;
            })
        .when(capacity)
        .execute(any());
    var config = mock(ConfigVault.class);
    var lease = Duration.ofMinutes(2);
    when(config.deletionLease()).thenReturn(lease);
    var dispatch =
        new ReconciliationTaskDispatch(
            tasks,
            publisher,
            persistence.bean(ExecuteDeletionUseCase.class),
            scheduler,
            executor,
            config);
    when(scheduler.scheduleRecovery(any(), any())).thenReturn(() -> {});
    var recovery =
        new ScheduleReconciliationRecoveryUseCaseImpl(
            dispatch,
            scheduler,
            executor,
            persistence.bean(DeletionObligationRepository.class),
            persistence.bean(RecoverDeletionsHandler.class),
            persistence.bean(TransactionManager.class));
    var wakes = new ArrayList<BrokerTaskAdmitted>();
    var listener = persistence.onBrokerTaskCommit(wakes::add);
    try (var registration = recovery.handle()) {
      var callbacks = ArgumentCaptor.<Supplier<BooleanSupplier>>captor();
      verify(scheduler, times(2)).scheduleRecovery(eq(executor), callbacks.capture());
      var signals = callbacks.getAllValues().getFirst();
      var missing = callbacks.getAllValues().getLast();
      assertThat(missing.get().getAsBoolean()).isFalse();
      assertThat(missing.get().getAsBoolean()).isFalse();
      assertThat(wakes).hasSize(1);
      var wake = wakes.getFirst();
      assertThat(wake.flow()).isEqualTo(BrokerTaskFlow.RECONCILE);
      UUID id = wake.taskId();
      var lost =
          tasks.claimBrokerTask(BrokerTaskFlow.RECONCILE, id, "lost-worker", lease).orElseThrow();
      tasks.confirmBrokerTaskDispatch(id);
      storage.fence(find(lost).orElseThrow());
      storage.deleteAuthorizedVersions(find(lost).orElseThrow());
      assertThat(count("outbox")).isZero();
      expire(lost);

      assertThat(signals.get().getAsBoolean()).isTrue();
      verify(publisher).publishTaskSignal(BrokerTaskFlow.RECONCILE, id, Duration.ZERO);
      dispatch.getExecution().handle(id);
      dispatch.getExecution().handle(id);
      assertThat(tasks.getById(id).orElseThrow().state())
          .isEqualTo(com.discordia.bis.application.model.valueObject.WorkerTaskState.COMPLETED);
      assertThat(count("outbox")).isEqualTo(1);
      verify(storage, times(2)).fence(any());
      verify(storage, times(2)).deleteAuthorizedVersions(any());
    } finally {
      persistence.removeListener(listener);
    }
  }

  @Test
  void lateCopySchedulesReconciliationAtomicallyOnlyForAnActiveObligationWithoutWork() {
    var source = new ObjectVersion("pending-bucket", "pending/" + request.uploadId(), 101);
    var input =
        new com.discordia.bis.application.usecase.validation.validateImage.ValidateImage(
            new com.discordia.bis.domain.model.ImageUpload(request.uploadId(), source),
            Instant.now(),
            "late-copy");
    var validation = new ValidationOperations(persistence);
    validation.prepare(input);
    UUID promotion = validation.beginPromotion(input, "validated-bucket").orElseThrow();
    application.admit(request);
    var recordCopy =
        new RecordPromotionUseCaseImpl(
            persistence.bean(TransactionManager.class),
            persistence.bean(UploadControlRepository.class),
            persistence.bean(PromotionRepository.class),
            Optional.of(
                new AdmitKnownReconciliationUseCaseImpl(
                    persistence.bean(RecoverDeletionsHandler.class))));
    var destination =
        new ObjectVersion("validated-bucket", input.upload().destinationObject(), 202);
    recordCopy.handle(new RecordPromotion(promotion, destination));
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM worker_task WHERE kind = 'RECONCILE'", Integer.class))
        .isZero();
    jdbc.update("DELETE FROM worker_task WHERE kind = 'DELETE'");
    var wakes = new ArrayList<BrokerTaskAdmitted>();
    var listener = persistence.onBrokerTaskCommit(wakes::add);
    try {
      persistence
          .transaction()
          .executeWithoutResult(
              status -> {
                recordCopy.handle(new RecordPromotion(promotion, destination));
                assertThat(wakes).isEmpty();
                status.setRollbackOnly();
              });
      assertThat(wakes).isEmpty();
      assertThat(
              jdbc.queryForObject(
                  "SELECT count(*) FROM worker_task WHERE kind = 'RECONCILE'", Integer.class))
          .isZero();
      recordCopy.handle(new RecordPromotion(promotion, destination));
      recordCopy.handle(new RecordPromotion(promotion, destination));
      assertThat(wakes).hasSize(1);
      assertThat(wakes.getFirst().flow()).isEqualTo(BrokerTaskFlow.RECONCILE);
      assertThat(
              jdbc.queryForObject(
                  "SELECT task_key FROM worker_task WHERE kind = 'RECONCILE'", String.class))
          .isEqualTo("reconcile:" + request.deletionId() + ":1");
      verifyNoInteractions(storage);
    } finally {
      persistence.removeListener(listener);
    }
  }

  @Test
  void targetedRecoveryRestoresMissingTaskAndPreservesCancellationOfUnknownSource() {
    request = request.toBuilder().build();

    application.admit(request);
    jdbc.execute("DELETE FROM worker_task");
    assertThat(application.recover(100)).isEqualTo(1);
    assertThat(application.recover(100)).isZero();
    assertThat(
            jdbc.queryForObject("SELECT source_bucket IS NULL FROM upload_control", Boolean.class))
        .isTrue();
  }

  @Test
  void completionRefreshesRequestNumberLoadedBeforeConcurrentAdmission() throws Exception {
    application.admit(request);
    var claim = claim();
    var loaded = new java.util.concurrent.CountDownLatch(1);
    var continueCompletion = new java.util.concurrent.CountDownLatch(1);
    try (var executor = Executors.newSingleThreadExecutor()) {
      var completed =
          executor.submit(
              () ->
                  store.transact(
                      () -> {
                        store.getDeletions().findById(request.deletionId()).orElseThrow();
                        loaded.countDown();
                        try {
                          if (!continueCompletion.await(15, TimeUnit.SECONDS))
                            throw new IllegalStateException("Concurrent admission did not finish");
                        } catch (InterruptedException error) {
                          Thread.currentThread().interrupt();
                          throw new IllegalStateException(error);
                        }
                        return complete(claim);
                      }));
      try {
        assertThat(loaded.await(15, TimeUnit.SECONDS)).isTrue();
        assertThat(
                application
                    .admit(request.toBuilder().eventId(UUID.randomUUID()).requestNo(2).build())
                    .accepted())
            .isTrue();
      } finally {
        continueCompletion.countDown();
      }
      assertThat(completed.get(15, TimeUnit.SECONDS)).isTrue();
    }
    var result =
        JsonMapper.builder()
            .build()
            .readTree(jdbc.queryForObject("SELECT payload::text FROM outbox", String.class));
    assertThat(result.get("request_no").asLong()).isEqualTo(2);
    assertThat(count("outbox")).isEqualTo(1);
  }

  @Test
  void deletionClosesUncertainPromotionAndLateCopyReportCannotPublishApproval() {
    var validation = new ValidationOperations(persistence);
    var command =
        new com.discordia.bis.application.usecase.validation.validateImage.ValidateImage(
            new com.discordia.bis.domain.model.ImageUpload(
                request.uploadId(),
                new ObjectVersion("pending-bucket", "pending/" + request.uploadId(), 101)),
            request.notBefore().minusSeconds(300),
            "original-finalize");
    validation.prepare(command);
    var promotion = validation.beginPromotion(command, "validated-bucket").orElseThrow();
    application.admit(request);
    assertThat(application.delete(claim())).isEqualTo(DeletionResult.COMPLETED);
    var copied = new ObjectVersion("validated-bucket", command.upload().destinationObject(), 202);
    validation.copied(promotion, copied);
    assertThat(
            validation.complete(
                command,
                com.discordia.bis.domain.model.ImageValidation.approved(
                    UploadKind.AVATAR, "image/png", 123),
                java.util.Optional.of(copied)))
        .isFalse();
    assertThat(jdbc.queryForObject("SELECT state FROM promotion", String.class))
        .isEqualTo("CLEANED");
    assertThat(count("outbox")).isEqualTo(1);
    assertThat(jdbc.queryForObject("SELECT event_type FROM outbox", String.class))
        .isEqualTo("AvatarObjectsDeletionCompleted.v2");
  }

  @Test
  void executionPreservesStoredBucketsAndAddsTheExactDestinationOfNewPromotions() {
    application.admit(request);
    var original =
        "[{\"bucket\":\"previous-bucket\",\"object\":\"avatars/" + request.uploadId() + "\"}]";
    jdbc.update(
        "UPDATE deletion_request SET locations = ?::jsonb WHERE deletion_id = ?",
        original,
        request.deletionId());
    jdbc.update(
        "INSERT INTO promotion(promotion_id, upload_id, destination_bucket, destination_object, state) "
            + "VALUES (?, ?, ?, ?, 'UNCERTAIN')",
        UUID.randomUUID(),
        request.uploadId(),
        "another-bucket",
        "avatars/" + request.uploadId());

    var work = find(claim()).orElseThrow();

    assertThat(work.locations())
        .containsExactlyInAnyOrder(
            new com.discordia.bis.application.model.valueObject.ObjectLocation(
                "previous-bucket", "avatars/" + request.uploadId()),
            new com.discordia.bis.application.model.valueObject.ObjectLocation(
                "another-bucket", "avatars/" + request.uploadId()));
  }

  private TaskClaim claim() {
    // Lease expiry is driven explicitly by SQL in these tests, not by the host clock.
    return application
        .claimAvailable(
            new com.discordia
                .bis
                .application
                .command
                .deletion
                .claimDeletionTasks
                .ClaimDeletionTasks(1, "test-worker", Duration.ofHours(1)))
        .claims()
        .getFirst();
  }

  private void expire(TaskClaim claim) {
    jdbc.update(
        "UPDATE worker_task SET lease_until = statement_timestamp() - INTERVAL '1 second' WHERE task_id = ?",
        claim.taskId());
  }

  private void due() {
    jdbc.execute("UPDATE worker_task SET next_attempt_at = scheduled_at WHERE state = 'READY'");
  }

  private int count(String table) {
    return jdbc.queryForObject(
        new StringBuilder("SELECT count(*) FROM ").append(table).toString(), Integer.class);
  }

  private boolean complete(TaskClaim claim) {
    return persistence
        .bean(
            com.discordia
                .bis
                .application
                .usecase
                .deletion
                .completeDeletion
                .CompleteDeletionUseCase
                .class)
        .handle(
            new com.discordia.bis.application.command.deletion.completeDeletion.CompleteDeletion(
                claim))
        .applied();
  }

  private java.util.Optional<com.discordia.bis.application.model.valueObject.DeletionWork> find(
      TaskClaim claim) {
    return persistence
        .bean(
            com.discordia
                .bis
                .application
                .usecase
                .deletion
                .transactionallyFindDeletionWork
                .TransactionallyFindDeletionWorkUseCase
                .class)
        .handle(
            new com.discordia.bis.application.query.deletion.findDeletionWork.FindDeletionWork(
                claim))
        .work();
  }
}
