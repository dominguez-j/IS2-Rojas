package com.discordia.bis.adapter.out.persistence;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.discordia.bis.application.exception.ThumbnailRejected;
import com.discordia.bis.application.model.valueObject.*;
import com.discordia.bis.application.port.in.*;
import com.discordia.bis.application.port.out.*;
import com.discordia.bis.application.usecase.deletion.admitDeletion.*;
import com.discordia.bis.application.usecase.thumbnail.completeThumbnail.CompleteThumbnailUseCase;
import com.discordia.bis.application.usecase.thumbnail.dispatchThumbnail.ThumbnailTaskDispatch;
import com.discordia.bis.application.usecase.thumbnail.executeThumbnail.ExecuteThumbnailUseCase;
import com.discordia.bis.application.usecase.thumbnail.prepareThumbnail.PrepareThumbnailUseCase;
import com.discordia.bis.application.usecase.validation.validateImage.ValidateImage;
import com.discordia.bis.domain.model.ImageUpload;
import com.discordia.bis.domain.model.ImageValidation;
import com.discordia.bis.domain.model.valueObject.ObjectVersion;
import com.discordia.bis.domain.model.valueObject.UploadKind;
import com.discordia.bis.support.ThumbnailSamples;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.*;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

class ThumbnailFlowTest {
  static final PostgresFixture POSTGRES = new PostgresFixture();
  static JpaPersistenceFixture persistence;
  static JdbcTemplate jdbc;
  TaskRepository tasks;
  ThumbnailRepository thumbnails;
  ThumbnailStorage storage;
  ThumbnailTransformer transformer;
  ThumbnailJob job;
  ValidateImage input;

  @BeforeAll
  static void start() {
    POSTGRES.start();
    var ds =
        new DriverManagerDataSource(
            POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
    Flyway.configure().dataSource(ds).load().migrate();
    jdbc = new JdbcTemplate(ds);
    persistence = new JpaPersistenceFixture(ds, true, true, true);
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
    thumbnails = persistence.bean(ThumbnailRepository.class);
    storage = persistence.bean(ThumbnailStorage.class);
    transformer = persistence.bean(ThumbnailTransformer.class);
    reset(storage, transformer);
    var sample = ThumbnailSamples.job();
    input =
        new ValidateImage(
            new ImageUpload(sample.uploadId(), sample.original()), Instant.now(), "google-test");
  }

  void approve() {
    var operations = new ValidationOperations(persistence);
    assertThat(operations.prepare(input)).isEqualTo(ValidationProgress.PROCESS);
    var promotion = operations.beginPromotion(input, "validated-bucket").orElseThrow();
    var destination = new ObjectVersion("validated-bucket", "avatars/" + input.upload().id(), 202);
    operations.copied(promotion, destination);
    assertThat(
            operations.complete(
                input,
                ImageValidation.approved(UploadKind.AVATAR, "image/png", 100),
                Optional.of(destination)))
        .isTrue();
    job = thumbnails.find(input.upload().id()).orElseThrow();
  }

  TaskClaim claim() {
    return tasks
        .claimTasksWithKind(
            Set.of(TaskKind.GENERATE_THUMBNAIL), 1, "test-thumbnail", Duration.ofMinutes(5))
        .getFirst();
  }

  long thumbnailEvents() {
    return jdbc.queryForObject(
        "SELECT count(*) FROM outbox WHERE event_type='AvatarThumbnailCompleted.v1'", Long.class);
  }

  @Test
  void approvalAdmitsOneJobAndTaskWithoutExternalWorkAndWorkerPublishesSeparately() {
    approve();
    assertThat(job.state()).isEqualTo(ThumbnailState.PENDING);
    verifyNoInteractions(storage, transformer);
    var operations = new ValidationOperations(persistence);
    assertThat(
            operations.complete(
                input,
                ImageValidation.approved(UploadKind.AVATAR, "image/png", 100),
                Optional.of(job.source())))
        .isFalse();
    assertThat(jdbc.queryForObject("SELECT count(*) FROM thumbnail_generation", Long.class))
        .isEqualTo(1);
    when(storage.find(any())).thenReturn(Optional.empty());
    when(transformer.transform(any())).thenReturn(ThumbnailSamples.content());
    when(storage.write(any(), any())).thenReturn(ThumbnailSamples.output(job));
    persistence.bean(ThumbnailApplicationService.class).execute(claim());
    var result = thumbnails.find(job.uploadId()).orElseThrow();
    assertThat(result.state()).isEqualTo(ThumbnailState.AVAILABLE);
    assertThat(result.eventId()).isEqualTo(job.eventId());
    assertThat(thumbnailEvents()).isEqualTo(1);
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM worker_task WHERE kind='PUBLISH_OUTBOX'", Long.class))
        .isEqualTo(2);
    String payload =
        jdbc.queryForObject(
            "SELECT payload::text FROM outbox WHERE event_type='AvatarThumbnailCompleted.v1'",
            String.class);
    assertThat(payload).contains("\"outcome\": \"AVAILABLE\"", "\"content_type\": \"image/webp\"");
    assertThat(payload).doesNotContain("ik.imagekit", "X-Goog", "x-goog");
  }

  @Test
  void durableApprovalWakesOnceAndRecoveryReemitsAConfirmedButLostThumbnailSignal() {
    var flow = BrokerTaskFlow.GENERATE_THUMBNAIL;
    var wakes = new ArrayList<UUID>();
    var listener =
        persistence.onBrokerTaskCommit(
            event -> {
              if (event.flow() == flow) wakes.add(event.taskId());
            });
    try {
      persistence
          .transaction()
          .executeWithoutResult(
              status -> {
                approve();
                assertThat(wakes).isEmpty();
                status.setRollbackOnly();
              });
      assertThat(wakes).isEmpty();
      approve();
      assertThat(wakes).hasSize(1);
    } finally {
      persistence.removeListener(listener);
    }
    verifyNoInteractions(storage, transformer);

    UUID id = wakes.getFirst();
    var repository = persistence.bean(BrokerTaskDispatchRepository.class);
    assertThat(
            repository.claimBrokerTask(
                BrokerTaskFlow.VALIDATE_IMAGE, id, "wrong-flow", Duration.ofMinutes(2)))
        .isEmpty();
    var abandoned =
        repository.claimBrokerTask(flow, id, "stopped-worker", Duration.ofMinutes(2)).orElseThrow();
    repository.confirmBrokerTaskDispatch(id);
    jdbc.update(
        "UPDATE worker_task SET lease_until = statement_timestamp() - interval '1 second' WHERE task_id = ?",
        id);
    jdbc.update(
        "UPDATE worker_dispatch_recovery SET next_scan_at = '-infinity' WHERE kind = 'GENERATE_THUMBNAIL'");

    var publisher = mock(BrokerTaskSignalPublisher.class);
    var scheduler = mock(PeriodicScheduler.class);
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
    when(config.thumbnailLease()).thenReturn(Duration.ofMinutes(5));
    var dispatch =
        new ThumbnailTaskDispatch(
            repository,
            publisher,
            persistence.bean(ExecuteThumbnailUseCase.class),
            scheduler,
            executor,
            config);
    dispatch.getRecovery().handle();
    var callback = ArgumentCaptor.<Supplier<BooleanSupplier>>captor();
    verify(scheduler).scheduleRecovery(eq(executor), callback.capture());
    assertThat(callback.getValue().get().getAsBoolean()).isTrue();
    verify(publisher).publishTaskSignal(flow, id, Duration.ZERO);
    assertThat(repository.startBrokerTaskRecovery(flow)).isEmpty();
    assertThat(tasks.markTaskCompleted(id, abandoned.token())).isFalse();
    verifyNoInteractions(storage, transformer);

    when(storage.find(any())).thenReturn(Optional.empty());
    when(transformer.transform(any())).thenReturn(ThumbnailSamples.content());
    when(storage.write(any(), any())).thenReturn(ThumbnailSamples.output(job));
    dispatch.getExecution().handle(id);
    dispatch.getExecution().handle(id);
    assertThat(thumbnails.find(job.uploadId()).orElseThrow().state())
        .isEqualTo(ThumbnailState.AVAILABLE);
    assertThat(thumbnailEvents()).isEqualTo(1);
    verify(transformer).transform(any());
    verifyNoMoreInteractions(publisher);
  }

  @Test
  void recoveryUsesExistingGenerationWithoutConsumingImagekitAgain() {
    approve();
    when(storage.find(any())).thenReturn(Optional.of(ThumbnailSamples.output(job)));
    persistence.bean(ThumbnailApplicationService.class).execute(claim());
    verifyNoInteractions(transformer);
    verify(storage, never()).write(any(), any());
    assertThat(thumbnailEvents()).isEqualTo(1);
  }

  @Test
  void oversizedOutputIsTerminalAndDoesNotConsumeFiveRequests() {
    approve();
    when(storage.find(any())).thenReturn(Optional.empty());
    when(transformer.transform(any())).thenThrow(new ThumbnailRejected("OUTPUT_TOO_LARGE"));
    persistence.bean(ThumbnailApplicationService.class).execute(claim());
    assertThat(thumbnails.find(job.uploadId()).orElseThrow().reason()).contains("OUTPUT_TOO_LARGE");
    assertThat(thumbnailEvents()).isEqualTo(1);
    assertThat(
            tasks.claimTasksWithKind(
                Set.of(TaskKind.GENERATE_THUMBNAIL), 1, "other", Duration.ofMinutes(5)))
        .isEmpty();
    verify(transformer, times(1)).transform(any());
  }

  @Test
  void fifthTechnicalFailureNotifiesOnceAndIsNotAutomaticallyReactivated() {
    approve();
    when(storage.find(any())).thenReturn(Optional.empty());
    when(transformer.transform(any())).thenThrow(new IllegalStateException("synthetic"));
    for (int attempt = 0; attempt < 5; attempt++) {
      persistence.bean(ThumbnailApplicationService.class).execute(claim());
      if (attempt < 4)
        jdbc.update(
            "UPDATE worker_task SET next_attempt_at=scheduled_at WHERE kind='GENERATE_THUMBNAIL'");
    }
    assertThat(thumbnails.find(job.uploadId()).orElseThrow().reason())
        .contains("TECHNICAL_ATTEMPTS_EXHAUSTED");
    assertThat(thumbnailEvents()).isEqualTo(1);
    assertThat(
            jdbc.queryForObject(
                "SELECT technical_failures FROM worker_task WHERE kind='GENERATE_THUMBNAIL'",
                Integer.class))
        .isEqualTo(5);
    assertThat(
            tasks.claimTasksWithKind(
                Set.of(TaskKind.GENERATE_THUMBNAIL), 1, "other", Duration.ofMinutes(5)))
        .isEmpty();
  }

  @Test
  void expiredOwnerCannotRenewOrFinishAfterReplacementClaimsTask() {
    approve();
    var old = claim();
    jdbc.update(
        "UPDATE worker_task SET lease_until=statement_timestamp()-interval '1 second' WHERE kind='GENERATE_THUMBNAIL'");
    var replacement = claim();
    assertThat(
            persistence.bean(PrepareThumbnailUseCase.class).handle(old, ThumbnailStage.TRANSFORM))
        .isEmpty();
    assertThat(
            persistence
                .bean(CompleteThumbnailUseCase.class)
                .handle(old, ThumbnailSamples.output(job))
                .applied())
        .isFalse();
    assertThat(
            persistence
                .bean(CompleteThumbnailUseCase.class)
                .handle(replacement, ThumbnailSamples.output(job))
                .applied())
        .isTrue();
    assertThat(thumbnailEvents()).isEqualTo(1);
  }

  @Test
  void deletionBeforeExecutionCancelsJobAndIncludesThumbnailFenceLocation() {
    approve();
    var request =
        new DeletionRequest(
            UUID.randomUUID(),
            UUID.randomUUID(),
            1,
            job.uploadId(),
            "REMOVED",
            Instant.now(),
            UploadKind.AVATAR);
    persistence.bean(AdmitDeletionHandler.class).handle(new AdmitDeletion(request));
    persistence.bean(ThumbnailApplicationService.class).execute(claim());
    assertThat(thumbnails.find(job.uploadId()).orElseThrow().state())
        .isEqualTo(ThumbnailState.CANCELLED);
    verifyNoInteractions(storage, transformer);
    assertThat(thumbnailEvents()).isZero();
    String family =
        jdbc.queryForObject("SELECT locations::text FROM deletion_request", String.class);
    assertThat(family).contains(job.destinationObject());
  }

  @Test
  void failureOfThumbnailAdmissionRollsBackValidationResultAndOutboxTogether() {
    var operations = new ValidationOperations(persistence);
    var promotion = operations.beginPromotion(input, "validated-bucket").orElseThrow();
    var destination = new ObjectVersion("validated-bucket", "avatars/" + input.upload().id(), 202);
    operations.copied(promotion, destination);
    jdbc.execute("ALTER TABLE thumbnail_generation ADD CONSTRAINT synthetic_failure CHECK(false)");
    try {
      assertThatThrownBy(
              () ->
                  operations.complete(
                      input,
                      ImageValidation.approved(UploadKind.AVATAR, "image/png", 100),
                      Optional.of(destination)))
          .isInstanceOf(RuntimeException.class);
      assertThat(jdbc.queryForObject("SELECT count(*) FROM outbox", Long.class)).isZero();
      assertThat(
              jdbc.queryForObject(
                  "SELECT count(*) FROM worker_task WHERE kind='GENERATE_THUMBNAIL'", Long.class))
          .isZero();
      assertThat(jdbc.queryForObject("SELECT state FROM inbox", String.class))
          .isEqualTo("ADMITTED");
    } finally {
      jdbc.execute("ALTER TABLE thumbnail_generation DROP CONSTRAINT synthetic_failure");
    }
  }

  @Test
  void twoWorkersCannotBothClaimOneJob() throws Exception {
    approve();
    try (var workers = Executors.newFixedThreadPool(2)) {
      var gate = new CountDownLatch(1);
      Callable<Integer> compete =
          () -> {
            gate.await();
            return tasks
                .claimTasksWithKind(
                    Set.of(TaskKind.GENERATE_THUMBNAIL),
                    1,
                    UUID.randomUUID().toString(),
                    Duration.ofMinutes(5))
                .size();
          };
      var first = workers.submit(compete);
      var second = workers.submit(compete);
      gate.countDown();
      assertThat(first.get(10, TimeUnit.SECONDS) + second.get(10, TimeUnit.SECONDS)).isEqualTo(1);
    }
  }

  @Test
  void cancellationDuringTransformationPreventsWritingAndPublication() {
    approve();
    when(storage.find(any())).thenReturn(Optional.empty());
    when(transformer.transform(any()))
        .thenAnswer(
            call -> {
              var deletion =
                  new DeletionRequest(
                      UUID.randomUUID(),
                      UUID.randomUUID(),
                      1,
                      job.uploadId(),
                      "REMOVED",
                      Instant.now(),
                      UploadKind.AVATAR);
              persistence.bean(AdmitDeletionHandler.class).handle(new AdmitDeletion(deletion));
              return ThumbnailSamples.content();
            });
    persistence.bean(ThumbnailApplicationService.class).execute(claim());
    assertThat(thumbnails.find(job.uploadId()).orElseThrow().state())
        .isEqualTo(ThumbnailState.CANCELLED);
    verify(storage, never()).write(any(), any());
    assertThat(thumbnailEvents()).isZero();
  }

  @Test
  void reservationIsRenewedOnlyAtTransformStageAndWriteIsDurableBeforeIo() {
    approve();
    var claimed =
        tasks
            .claimTasksWithKind(
                Set.of(TaskKind.GENERATE_THUMBNAIL), 1, "short", Duration.ofSeconds(30))
            .getFirst();
    var prepare = persistence.bean(PrepareThumbnailUseCase.class);
    prepare.handle(claimed, ThumbnailStage.TRANSFORM);
    var renewed = tasks.getById(claimed.taskId()).orElseThrow().leaseUntil();
    assertThat(renewed).isAfter(claimed.leaseUntil().plusSeconds(240));
    prepare.handle(claimed, ThumbnailStage.WRITE);
    assertThat(tasks.getById(claimed.taskId()).orElseThrow().leaseUntil()).isEqualTo(renewed);
    assertThat(thumbnails.find(job.uploadId()).orElseThrow().state())
        .isEqualTo(ThumbnailState.WRITING);
  }

  @Test
  void outputCommitFailureRecoversGcsWithoutAnotherTransformation() {
    approve();
    when(storage.find(any()))
        .thenReturn(Optional.empty(), Optional.of(ThumbnailSamples.output(job)));
    when(transformer.transform(any())).thenReturn(ThumbnailSamples.content());
    when(storage.write(any(), any())).thenReturn(ThumbnailSamples.output(job));
    jdbc.execute(
        "ALTER TABLE outbox ADD CONSTRAINT synthetic_thumbnail_failure CHECK(event_type <> 'AvatarThumbnailCompleted.v1')");
    try {
      persistence.bean(ThumbnailApplicationService.class).execute(claim());
      assertThat(thumbnailEvents()).isZero();
      assertThat(thumbnails.find(job.uploadId()).orElseThrow().state())
          .isEqualTo(ThumbnailState.WRITING);
    } finally {
      jdbc.execute("ALTER TABLE outbox DROP CONSTRAINT synthetic_thumbnail_failure");
    }
    jdbc.update(
        "UPDATE worker_task SET next_attempt_at=scheduled_at WHERE kind='GENERATE_THUMBNAIL'");
    persistence.bean(ThumbnailApplicationService.class).execute(claim());
    assertThat(thumbnailEvents()).isEqualTo(1);
    verify(transformer, times(1)).transform(any());
    verify(storage, times(1)).write(any(), any());
  }

  @Test
  void onlyOutboxPublishesAndBrokerRetryDoesNotRegenerateThumbnail() {
    approve();
    when(storage.find(any())).thenReturn(Optional.of(ThumbnailSamples.output(job)));
    var publisher = persistence.bean(EventPublisher.class);
    reset(publisher);
    persistence.bean(ThumbnailApplicationService.class).execute(claim());
    verifyNoInteractions(publisher, transformer);
    var publication =
        tasks
            .claimTasksWithKind(
                Set.of(TaskKind.PUBLISH_OUTBOX), 10, "publisher", Duration.ofMinutes(2))
            .stream()
            .filter(
                value ->
                    persistence
                        .bean(PayloadService.class)
                        .getUuidFromPayload(value.payload(), "event_id")
                        .equals(job.eventId()))
            .findFirst()
            .orElseThrow();
    doThrow(new IllegalStateException("synthetic broker failure")).when(publisher).publish(any());
    assertThat(
            persistence
                .bean(OutboxPublicationApplicationService.class)
                .publish(publication)
                .confirmed())
        .isFalse();
    assertThat(thumbnails.find(job.uploadId()).orElseThrow().state())
        .isEqualTo(ThumbnailState.AVAILABLE);
    jdbc.update(
        "UPDATE worker_task SET next_attempt_at=scheduled_at WHERE task_id=?",
        publication.taskId());
    doNothing().when(publisher).publish(any());
    var retry =
        tasks
            .claimTasksWithKind(
                Set.of(TaskKind.PUBLISH_OUTBOX), 1, "publisher-retry", Duration.ofMinutes(2))
            .getFirst();
    assertThat(
            persistence.bean(OutboxPublicationApplicationService.class).publish(retry).confirmed())
        .isTrue();
    var captured = ArgumentCaptor.forClass(PendingEvent.class);
    verify(publisher, times(2)).publish(captured.capture());
    assertThat(captured.getValue().id()).isEqualTo(job.eventId());
    assertThat(captured.getValue().type()).isEqualTo(ContractVault.THUMBNAIL_COMPLETED_EVENT_TYPE);
    assertThat(captured.getValue().routingKey())
        .isEqualTo(ContractVault.THUMBNAIL_COMPLETED_ROUTING_KEY);
    assertThat(
            jdbc.queryForObject(
                "SELECT state FROM outbox WHERE event_id=?", String.class, job.eventId()))
        .isEqualTo("SENT");
  }
}
