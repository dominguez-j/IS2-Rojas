package com.discordia.bis.adapter.out.persistence;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.discordia.bis.application.command.thumbnail.admitThumbnail.AdmitThumbnailHandler;
import com.discordia.bis.application.model.valueObject.*;
import com.discordia.bis.application.port.in.ThumbnailApplicationService;
import com.discordia.bis.application.port.out.*;
import com.discordia.bis.application.query.thumbnail.findMissingThumbnails.FindMissingThumbnailsHandler;
import com.discordia.bis.application.usecase.thumbnail.recoverMissingThumbnails.*;
import com.discordia.bis.application.usecase.validation.validateImage.ValidateImage;
import com.discordia.bis.domain.model.*;
import com.discordia.bis.domain.model.valueObject.ObjectVersion;
import com.discordia.bis.domain.model.valueObject.UploadKind;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.*;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

class MissingThumbnailRecoveryTest {
  static final PostgresFixture POSTGRES = new PostgresFixture();
  static JpaPersistenceFixture persistence;
  static JdbcTemplate jdbc;
  TaskRepository tasks;
  ThumbnailRecoveryRepository sources;

  @BeforeAll
  static void start() {
    POSTGRES.start();
    var ds =
        new DriverManagerDataSource(
            POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
    Flyway.configure().dataSource(ds).load().migrate();
    jdbc = new JdbcTemplate(ds);
    persistence = new JpaPersistenceFixture(ds, true, true, true, true);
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
    tasks = persistence.bean(TaskRepository.class);
    sources = persistence.bean(ThumbnailRecoveryRepository.class);
    reset(persistence.bean(ThumbnailStorage.class), persistence.bean(ThumbnailTransformer.class));
  }

  ValidateImage legacyApproval() {
    var id = UUID.randomUUID();
    var input =
        new ValidateImage(
            new ImageUpload(id, new ObjectVersion("pending-bucket", "pending/" + id, 101)),
            persistence.bean(TimeProvider.class).now().minusSeconds(1),
            "synthetic");
    var operations = new ValidationOperations(persistence);
    assertThat(operations.prepare(input)).isEqualTo(ValidationProgress.PROCESS);
    var promotion = operations.beginPromotion(input, "validated-bucket").orElseThrow();
    var destination = new ObjectVersion("validated-bucket", "avatars/" + id, 202);
    operations.copied(promotion, destination);
    assertThat(
            operations.complete(
                input,
                ImageValidation.approved(UploadKind.AVATAR, "image/png", 100),
                Optional.of(destination)))
        .isTrue();
    // Simula la misma aprobación durable sin el derivado, como una carga admitida con TN apagada.
    jdbc.update("DELETE FROM thumbnail_generation WHERE upload_id=?", id);
    jdbc.update("DELETE FROM worker_task WHERE task_key=?", "thumbnail:" + id);
    return input;
  }

  TaskClaim claim() {
    var config = persistence.bean(ConfigVault.class);
    var window =
        ThumbnailRecoveryWindow.containing(
            persistence.bean(TimeProvider.class).now(), config.missingThumbnailRecoveryInterval());
    tasks.enqueueTask(
        window.taskKey(),
        TaskKind.RECOVER_MISSING_THUMBNAILS,
        persistence
            .bean(PayloadService.class)
            .buildPayloadFromMap(Map.of("window_start", window.startsAt().toString())),
        window.startsAt());
    return tasks
        .claimTasksWithKind(
            Set.of(TaskKind.RECOVER_MISSING_THUMBNAILS), 1, "test-recovery", Duration.ofMinutes(5))
        .getFirst();
  }

  long count(String table) {
    return jdbc.queryForObject("SELECT count(*) FROM " + table, Long.class);
  }

  @Test
  void reclaimsDueRecoveryAfterReadingExistingTaskInSameTransaction() {
    var first = claim();
    assertThat(tasks.recordFailure(first.taskId(), first.token())).isTrue();
    jdbc.update(
        "UPDATE worker_task SET next_attempt_at=statement_timestamp() WHERE task_id=?",
        first.taskId());
    var existing = tasks.getById(first.taskId()).orElseThrow();
    var retried =
        persistence
            .bean(TransactionManager.class)
            .transact(
                () -> {
                  assertThat(
                          tasks.enqueueTask(
                              existing.taskKey(),
                              existing.kind(),
                              existing.payload(),
                              existing.scheduledAt()))
                      .isFalse();
                  return tasks
                      .claimTasksWithKind(
                          Set.of(TaskKind.RECOVER_MISSING_THUMBNAILS),
                          1,
                          "retry-recovery",
                          Duration.ofMinutes(5))
                      .getFirst();
                });

    assertThat(retried.taskId()).isEqualTo(first.taskId());
    assertThat(retried.token()).isNotEqualTo(first.token());
    assertThat(tasks.getByIdAndTokenIfOwned(retried.taskId(), retried.token()))
        .hasValueSatisfying(
            task -> {
              assertThat(task.leaseUntil()).isEqualTo(retried.leaseUntil());
              assertThat(task.leaseOwner()).isEqualTo("retry-recovery");
              assertThat(task.technicalFailures()).isEqualTo(1);
            });
  }

  @Test
  void admitsEveryPageWithoutExecutingAndRepeatedScanPreservesIdentity() {
    var uploads = new ArrayList<ValidateImage>();
    for (int i = 0; i < 5; i++) uploads.add(legacyApproval());
    var claim = claim();
    assertThat(persistence.bean(RecoverMissingThumbnailsUseCase.class).handle(claim)).isEqualTo(5);
    assertThat(count("thumbnail_generation")).isEqualTo(5);
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM worker_task WHERE kind='GENERATE_THUMBNAIL' AND state='READY'",
                Long.class))
        .isEqualTo(5);
    assertThat(tasks.getById(claim.taskId()).orElseThrow().state())
        .isEqualTo(WorkerTaskState.COMPLETED);
    assertThat(persistence.bean(RecoverMissingThumbnailsUseCase.class).handle(claim)).isZero();
    assertThat(sources.findCandidates(Optional.empty(), 100)).isEmpty();
    for (var input : uploads) {
      var job = persistence.bean(ThumbnailRepository.class).find(input.upload().id()).orElseThrow();
      assertThat(job.original()).isEqualTo(input.upload().source());
      assertThat(job.source())
          .isEqualTo(new ObjectVersion("validated-bucket", "avatars/" + input.upload().id(), 202));
      assertThat(job.state()).isEqualTo(ThumbnailState.PENDING);
    }
    verifyNoInteractions(
        persistence.bean(ThumbnailStorage.class), persistence.bean(ThumbnailTransformer.class));
    assertThat(count("outbox")).isEqualTo(5); // Solo los resultados originales de aprobación.
  }

  @Test
  void applicationServiceSchedulesOneDurableWindowWithoutClaimingGenerationTasks() {
    legacyApproval();
    var scheduler = persistence.bean(PeriodicScheduler.class);
    var executor = persistence.bean("thumbnailRecoveryTaskExecutor", TaskExecutor.class);
    reset(scheduler, executor);
    var capacity = mock(TaskExecutor.Capacity.class);
    var registration = mock(PeriodicScheduler.Registration.class);
    when(scheduler.schedule(any(), any())).thenReturn(registration);
    when(executor.reserve()).thenReturn(capacity);
    when(capacity.size()).thenReturn(1);
    doAnswer(
            call -> {
              call.getArgument(0, Runnable.class).run();
              return null;
            })
        .when(capacity)
        .execute(any());
    try (var ignored =
        persistence
            .bean(ThumbnailApplicationService.class)
            .startMissingThumbnailRecovery(Duration.ofSeconds(1))) {
      var callback = ArgumentCaptor.forClass(Runnable.class);
      verify(scheduler).schedule(callback.capture(), eq(Duration.ofSeconds(1)));
      callback.getValue().run();
      callback.getValue().run();
    }
    verify(registration).close();
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM worker_task WHERE kind='RECOVER_MISSING_THUMBNAILS'",
                Long.class))
        .isEqualTo(1);
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM worker_task WHERE kind='GENERATE_THUMBNAIL' AND state='READY' AND lease_token IS NULL",
                Long.class))
        .isEqualTo(1);
    verifyNoInteractions(
        persistence.bean(ThumbnailTransformer.class), persistence.bean(ThumbnailStorage.class));
  }

  @Test
  void excludesCancelledRejectedUncertainMismatchedAndExistingJobsEvenWhenFailed() {
    var eligible = legacyApproval();
    var cancelled = legacyApproval();
    jdbc.update(
        "UPDATE upload_control SET deletion_requested_at=statement_timestamp() WHERE upload_id=?",
        cancelled.upload().id());
    var rejected = legacyApproval();
    jdbc.update(
        "UPDATE inbox SET result=jsonb_set(result,'{outcome}','\"REJECTED\"') WHERE operation_key=?",
        rejected.operationKey());
    var uncertain = legacyApproval();
    jdbc.update(
        "UPDATE promotion SET state='UNCERTAIN' WHERE upload_id=?", uncertain.upload().id());
    var wrongGeneration = legacyApproval();
    jdbc.update(
        "UPDATE promotion SET destination_generation=999 WHERE upload_id=?",
        wrongGeneration.upload().id());
    var pendingReceipt = legacyApproval();
    jdbc.update(
        "UPDATE inbox SET state='ADMITTED' WHERE operation_key=?", pendingReceipt.operationKey());
    var failed = legacyApproval();
    var source = sources.findCandidate(failed.upload().id()).orElseThrow();
    persistence
        .bean(TransactionManager.class)
        .mutate(() -> persistence.bean(AdmitThumbnailHandler.class).handle(source));
    var job = persistence.bean(ThumbnailRepository.class).find(failed.upload().id()).orElseThrow();
    persistence
        .bean(TransactionManager.class)
        .mutate(
            () ->
                persistence
                    .bean(ThumbnailRepository.class)
                    .save(job.failed("TECHNICAL_ATTEMPTS_EXHAUSTED", Instant.now())));
    jdbc.update(
        "UPDATE worker_task SET state='EXHAUSTED',technical_failures=5 WHERE task_key=?",
        job.taskKey());
    var orphanTask = legacyApproval();
    tasks.enqueueTask(
        "thumbnail:" + orphanTask.upload().id(),
        TaskKind.GENERATE_THUMBNAIL,
        persistence
            .bean(PayloadService.class)
            .buildPayloadFromUuid("upload_id", orphanTask.upload().id()),
        Instant.now());
    assertThat(sources.findCandidates(Optional.empty(), 100))
        .extracting(ThumbnailAdmission::uploadId)
        .containsExactly(eligible.upload().id());
    assertThat(persistence.bean(RecoverMissingThumbnailsUseCase.class).handle(claim()))
        .isEqualTo(1);
    assertThat(persistence.bean(ThumbnailRepository.class).find(failed.upload().id()).orElseThrow())
        .isEqualTo(
            job.failed(
                "TECHNICAL_ATTEMPTS_EXHAUSTED",
                persistence
                    .bean(ThumbnailRepository.class)
                    .find(failed.upload().id())
                    .orElseThrow()
                    .completedAt()
                    .orElseThrow()));
  }

  @Test
  void concurrentInstancesOnlyOneClaimsWindowAndStaleOwnerCannotAdmit() throws Exception {
    legacyApproval();
    var old = claim();
    jdbc.update(
        "UPDATE worker_task SET lease_until=statement_timestamp()-interval '1 second' WHERE task_id=?",
        old.taskId());
    try (var pool = Executors.newFixedThreadPool(2)) {
      var start = new CountDownLatch(1);
      Callable<List<TaskClaim>> take =
          () -> {
            start.await();
            return tasks.claimTasksWithKind(
                Set.of(TaskKind.RECOVER_MISSING_THUMBNAILS),
                1,
                "competitor",
                Duration.ofMinutes(5));
          };
      var a = pool.submit(take);
      var b = pool.submit(take);
      start.countDown();
      var winners = new ArrayList<TaskClaim>(a.get(10, TimeUnit.SECONDS));
      winners.addAll(b.get(10, TimeUnit.SECONDS));
      assertThat(winners).hasSize(1);
      assertThat(persistence.bean(RecoverMissingThumbnailsUseCase.class).handle(old)).isZero();
      assertThat(count("thumbnail_generation")).isZero();
      assertThat(persistence.bean(RecoverMissingThumbnailsUseCase.class).handle(winners.getFirst()))
          .isEqualTo(1);
    }
  }

  RecoverMissingThumbnailsUseCase custom(
      FindMissingThumbnailsHandler find, AdmitThumbnailHandler admit) {
    return new RecoverMissingThumbnailsUseCaseImpl(
        persistence.bean(ConfigVault.class),
        persistence.bean(TransactionManager.class),
        tasks,
        persistence.bean(UploadControlRepository.class),
        sources,
        find,
        admit);
  }

  @Test
  void cancellationBetweenDiscoveryAndAdmissionIsRecheckedUnderUploadLock() {
    var input = legacyApproval();
    var delegate = persistence.bean(FindMissingThumbnailsHandler.class);
    FindMissingThumbnailsHandler cancelAfterRead =
        (cursor, limit) -> {
          var page = delegate.handle(cursor, limit);
          jdbc.update(
              "UPDATE upload_control SET deletion_requested_at=statement_timestamp() WHERE upload_id=?",
              input.upload().id());
          return page;
        };
    assertThat(
            custom(cancelAfterRead, persistence.bean(AdmitThumbnailHandler.class)).handle(claim()))
        .isZero();
    assertThat(count("thumbnail_generation")).isZero();
  }

  @Test
  void failedAdmissionRollsBackSnapshotAndTaskAndRetryDoesNotDuplicatePreviousProgress() {
    legacyApproval();
    var claim = claim();
    var admission = persistence.bean(AdmitThumbnailHandler.class);
    var failing =
        custom(
            persistence.bean(FindMissingThumbnailsHandler.class),
            candidate -> {
              admission.handle(candidate);
              throw new IllegalStateException("synthetic");
            });
    assertThat(failing.handle(claim)).isZero();
    assertThat(count("thumbnail_generation")).isZero();
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM worker_task WHERE kind='GENERATE_THUMBNAIL'", Long.class))
        .isZero();
    assertThat(tasks.getById(claim.taskId()).orElseThrow().technicalFailures()).isEqualTo(1);
    jdbc.update(
        "UPDATE worker_task SET next_attempt_at=scheduled_at WHERE task_id=?", claim.taskId());
    assertThat(persistence.bean(RecoverMissingThumbnailsUseCase.class).handle(claim()))
        .isEqualTo(1);
    assertThat(count("thumbnail_generation")).isEqualTo(1);
  }

  @Test
  void admissionKeepsCommittedProgressWhenWorkerLosesLeaseBetweenPages() {
    for (int i = 0; i < 3; i++) legacyApproval();
    var claim = claim();
    var admission = persistence.bean(AdmitThumbnailHandler.class);
    var calls = new java.util.concurrent.atomic.AtomicInteger();
    var interrupted =
        custom(
            persistence.bean(FindMissingThumbnailsHandler.class),
            candidate -> {
              boolean created = admission.handle(candidate);
              if (calls.incrementAndGet() == 2)
                jdbc.update(
                    "UPDATE worker_task SET lease_until=statement_timestamp()-interval '1 second' WHERE task_id=?",
                    claim.taskId());
              return created;
            });
    assertThat(interrupted.handle(claim)).isEqualTo(2);
    assertThat(count("thumbnail_generation")).isEqualTo(2);
    assertThat(persistence.bean(RecoverMissingThumbnailsUseCase.class).handle(claim()))
        .isEqualTo(1);
    assertThat(count("thumbnail_generation")).isEqualTo(3);
  }
}
