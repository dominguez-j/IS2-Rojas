package com.discordia.bis.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.discordia.bis.adapter.in.messaging.GcsEventDecoder;
import com.discordia.bis.adapter.in.messaging.PubSubValidationReceiver;
import com.discordia.bis.adapter.out.image.StructuralImageInspector;
import com.discordia.bis.adapter.out.logging.Slf4jWorkflowLog;
import com.discordia.bis.adapter.out.persistence.repository.*;
import com.discordia.bis.adapter.service.ImageValidationAdapterServiceImpl;
import com.discordia.bis.adapter.shared.TransactionUtilities;
import com.discordia.bis.application.command.outbox.claimPublicationTasks.ClaimPublicationTasksHandlerImpl;
import com.discordia.bis.application.command.outbox.confirmPublication.ConfirmPublication;
import com.discordia.bis.application.command.outbox.confirmPublication.ConfirmPublicationHandler;
import com.discordia.bis.application.command.outbox.confirmPublication.ConfirmPublicationHandlerImpl;
import com.discordia.bis.application.command.outbox.recordPublicationFailure.RecordPublicationFailureHandler;
import com.discordia.bis.application.command.validation.beginPromotion.BeginPromotion;
import com.discordia.bis.application.command.validation.completeValidation.CompleteValidation;
import com.discordia.bis.application.command.validation.recordValidationFailure.RecordValidationFailure;
import com.discordia.bis.application.exception.MessageConflict;
import com.discordia.bis.application.exception.MissingOutboxEvent;
import com.discordia.bis.application.model.valueObject.BrokerTaskFlow;
import com.discordia.bis.application.model.valueObject.InboxState;
import com.discordia.bis.application.model.valueObject.OutboxState;
import com.discordia.bis.application.model.valueObject.PendingEvent;
import com.discordia.bis.application.model.valueObject.PromotionState;
import com.discordia.bis.application.model.valueObject.SourceImage;
import com.discordia.bis.application.model.valueObject.TaskClaim;
import com.discordia.bis.application.model.valueObject.TaskKind;
import com.discordia.bis.application.model.valueObject.ValidationProgress;
import com.discordia.bis.application.model.valueObject.WorkerTaskState;
import com.discordia.bis.application.port.in.ImageDeletionApplicationService;
import com.discordia.bis.application.port.in.ImageValidationApplicationService;
import com.discordia.bis.application.port.in.OutboxPublicationApplicationService;
import com.discordia.bis.application.port.out.BrokerTaskSignalPublisher;
import com.discordia.bis.application.port.out.EventPublisher;
import com.discordia.bis.application.port.out.ImageStorage;
import com.discordia.bis.application.port.out.OutboxRepository;
import com.discordia.bis.application.port.out.PayloadService;
import com.discordia.bis.application.port.out.PeriodicScheduler;
import com.discordia.bis.application.port.out.TaskExecutor;
import com.discordia.bis.application.port.out.WorkflowLog;
import com.discordia.bis.application.query.outbox.findPendingEvent.FindPendingEvent;
import com.discordia.bis.application.query.outbox.findPendingEvent.FindPendingEventHandler;
import com.discordia.bis.application.result.CommandCompletedResult;
import com.discordia.bis.application.result.MutationResult;
import com.discordia.bis.application.result.PromotionResult;
import com.discordia.bis.application.result.ValidationResult;
import com.discordia.bis.application.service.ImageValidationApplicationServiceImpl;
import com.discordia.bis.application.service.OutboxPublicationApplicationServiceImpl;
import com.discordia.bis.application.usecase.outbox.claimPublicationTasks.ClaimPublicationTasksUseCaseImpl;
import com.discordia.bis.application.usecase.outbox.confirmPublication.ConfirmPublicationUseCaseImpl;
import com.discordia.bis.application.usecase.outbox.publishPendingEvent.PublishPendingEventUseCaseImpl;
import com.discordia.bis.application.usecase.validation.admitValidation.AdmitValidationUseCase;
import com.discordia.bis.application.usecase.validation.beginPromotion.BeginPromotionUseCase;
import com.discordia.bis.application.usecase.validation.completeValidation.CompleteValidationUseCase;
import com.discordia.bis.application.usecase.validation.dispatchValidation.ValidationTaskDispatch;
import com.discordia.bis.application.usecase.validation.executeValidation.ExecuteValidationUseCase;
import com.discordia.bis.application.usecase.validation.finalizeValidation.FinalizeValidationUseCaseImpl;
import com.discordia.bis.application.usecase.validation.recordValidationFailure.RecordValidationFailureUseCase;
import com.discordia.bis.application.usecase.validation.validateImage.ValidateImage;
import com.discordia.bis.application.usecase.validation.validateImage.ValidateImageUseCaseImpl;
import com.discordia.bis.configuration.validation.ValidationProperties;
import com.discordia.bis.domain.model.ImageUpload;
import com.discordia.bis.domain.model.ImageValidation;
import com.discordia.bis.domain.model.valueObject.ObjectVersion;
import com.discordia.bis.domain.model.valueObject.UploadKind;
import com.discordia.bis.support.ImageSamples;
import com.discordia.bis.support.TestVaults;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import java.util.stream.IntStream;
import java.util.zip.CRC32;
import org.awaitility.Awaitility;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

class ValidationFlowTest {
  private static final PostgresFixture POSTGRES = new PostgresFixture();
  private static JdbcTemplate jdbc;
  private static PersistenceStore store;
  private static JpaPersistenceFixture persistence;
  private static TransactionTemplate tx;
  private ValidationOperations repository;
  private TaskRepositoryAdapter tasks;
  private OutboxRepositoryAdapter outbox;
  private ImageStorage storage;
  private ValidateImage command;
  private ObjectVersion destination;
  private SourceImage image;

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
    tx = persistence.transaction();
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
    tasks = persistence.bean(TaskRepositoryAdapter.class);
    Mockito.reset(persistence.bean(ImageStorage.class));
    repository = new ValidationOperations(persistence);
    outbox = persistence.bean(OutboxRepositoryAdapter.class);
    var id = UUID.randomUUID();
    command =
        new ValidateImage(
            new ImageUpload(id, new ObjectVersion("pending-bucket", "pending/" + id, 101)),
            Instant.parse("2026-10-08T12:00:00.123456789Z"),
            "google-1");
    destination = new ObjectVersion("validated-bucket", command.upload().destinationObject(), 202);
    byte[] bytes = ImageSamples.image("png");
    image = new SourceImage(bytes.length, bytes);
    storage = mock(ImageStorage.class);
    when(storage.read(any())).thenReturn(image);
    when(storage.promote(any(), any(), any())).thenReturn(destination);
  }

  @Test
  void admissionAcknowledgesBeforeImageWorkAndSurvivesWorkerReplacement() {
    var admission = persistence.bean(AdmitValidationUseCase.class);
    assertThat(admission.handle(command).taskCreated()).isTrue();
    assertThat(
            admission
                .handle(new ValidateImage(command.upload(), command.uploadedAt(), "redelivery"))
                .taskCreated())
        .isFalse();
    assertThat(jdbc.queryForObject("SELECT state FROM inbox", String.class)).isEqualTo("ADMITTED");
    assertThat(count("worker_task")).isEqualTo(1);
    assertThat(count("outbox")).isZero();
    var realStorage = persistence.bean(ImageStorage.class);
    Mockito.verifyNoInteractions(realStorage);
    when(realStorage.read(any())).thenReturn(image);
    when(realStorage.promote(any(), any(), any())).thenReturn(destination);
    var claim =
        tasks
            .claimTasksWithKind(
                Set.of(TaskKind.VALIDATE_IMAGE), 1, "replacement", Duration.ofMinutes(2))
            .getFirst();
    assertThat(persistence.bean(ExecuteValidationUseCase.class).handle(claim).isTerminal())
        .isTrue();
    assertThat(jdbc.queryForObject("SELECT state FROM inbox", String.class)).isEqualTo("COMPLETED");
    assertThat(tasks.getById(claim.taskId()).orElseThrow().state())
        .isEqualTo(WorkerTaskState.COMPLETED);
    assertThat(count("outbox")).isEqualTo(1);
  }

  @Test
  void lostValidationSignalIsRecoveredAndReplayedByIdentityWithoutDuplicateWork() {
    var flow = BrokerTaskFlow.VALIDATE_IMAGE;
    var admission = persistence.bean(AdmitValidationUseCase.class);
    var wakes = new java.util.ArrayList<UUID>();
    var listener =
        persistence.onBrokerTaskCommit(
            event -> {
              if (event.flow() == flow) wakes.add(event.taskId());
            });
    try {
      tx.executeWithoutResult(
          status -> {
            admission.handle(command);
            assertThat(wakes).isEmpty();
            status.setRollbackOnly();
          });
      assertThat(wakes).isEmpty();
      assertThat(admission.handle(command).taskCreated()).isTrue();
      assertThat(admission.handle(command).taskCreated()).isFalse();
      assertThat(wakes).hasSize(1);
    } finally {
      persistence.removeListener(listener);
    }
    UUID id = wakes.getFirst();
    var lease = Duration.ofMinutes(2);
    jdbc.update(
        "UPDATE worker_dispatch_recovery SET next_scan_at = '-infinity' WHERE kind = 'VALIDATE_IMAGE'");
    var publisher = mock(BrokerTaskSignalPublisher.class);
    var scheduler = mock(PeriodicScheduler.class);
    var signals = new java.util.ArrayDeque<Runnable>();
    when(scheduler.scheduleOnce(any(), any()))
        .thenAnswer(call -> signals.add(call.getArgument(0, Runnable.class)));
    var executor = mock(TaskExecutor.class);
    var capacity = mock(TaskExecutor.Capacity.class);
    when(executor.reserve()).thenReturn(capacity);
    when(capacity.size()).thenReturn(1);
    Mockito.doAnswer(
            call -> {
              call.getArgument(0, Runnable.class).run();
              return null;
            })
        .when(capacity)
        .execute(any());

    var realStorage = persistence.bean(ImageStorage.class);
    when(realStorage.read(any())).thenReturn(image);
    when(realStorage.promote(any(), any(), any())).thenReturn(destination);
    var config = mock(com.discordia.bis.application.port.out.ConfigVault.class);
    when(config.validationLease()).thenReturn(lease);
    var dispatch =
        new ValidationTaskDispatch(
            tasks,
            publisher,
            persistence.bean(ExecuteValidationUseCase.class),
            scheduler,
            executor,
            config);
    doThrow(new IllegalStateException("unconfirmed"))
        .doNothing()
        .when(publisher)
        .publishTaskSignal(flow, id, Duration.ZERO);
    dispatch.getWake().handle(id);
    signals.removeFirst().run();
    verify(scheduler).scheduleOnce(any(), Mockito.eq(Duration.ofSeconds(10)));
    assertThat(jdbc.queryForObject("SELECT state FROM inbox", String.class)).isEqualTo("ADMITTED");
    assertThat(tasks.getById(id).orElseThrow().technicalFailures()).isZero();
    assertThat(
            jdbc.queryForObject(
                "SELECT dispatch_confirmed_at IS NULL FROM worker_task WHERE task_id = ?",
                Boolean.class,
                id))
        .isTrue();
    // También se puede perder una señal que el broker había confirmado.
    tasks.confirmBrokerTaskDispatch(id);
    dispatch.getRecovery().handle();
    var callback = ArgumentCaptor.<Supplier<BooleanSupplier>>captor();
    verify(scheduler).scheduleRecovery(Mockito.eq(executor), callback.capture());
    assertThat(callback.getValue().get().getAsBoolean()).isTrue();
    verify(publisher, times(2)).publishTaskSignal(flow, id, Duration.ZERO);

    dispatch.getExecution().handle(id);
    dispatch.getExecution().handle(id);
    assertThat(tasks.pendingDelay(flow, id)).isEmpty();
    assertThat(count("outbox")).isEqualTo(1);
    verify(realStorage).read(any());
    verify(realStorage).promote(any(), any(), any());
    Mockito.verifyNoMoreInteractions(publisher);
  }

  @Test
  void expiredValidationCannotPromotePublishOrChargeTheReplacementAttempt() {
    var admission = persistence.bean(AdmitValidationUseCase.class);
    admission.handle(command);
    var old =
        tasks
            .claimTasksWithKind(Set.of(TaskKind.VALIDATE_IMAGE), 1, "old", Duration.ofMinutes(2))
            .getFirst();
    jdbc.update(
        "UPDATE worker_task SET lease_until = statement_timestamp() - INTERVAL '1 second' WHERE state = 'RUNNING'");
    var current =
        tasks
            .claimTasksWithKind(Set.of(TaskKind.VALIDATE_IMAGE), 1, "new", Duration.ofMinutes(2))
            .getFirst();
    var stale = command.claimedBy(old);
    assertThat(
            persistence
                .bean(BeginPromotionUseCase.class)
                .handle(new BeginPromotion(stale, "validated-bucket"))
                .promotionId())
        .isEmpty();
    assertThat(
            persistence
                .bean(CompleteValidationUseCase.class)
                .handle(
                    new CompleteValidation(
                        stale,
                        ImageValidation.rejected("INVALID_IMAGE_FORMAT", 3),
                        Optional.empty()))
                .applied())
        .isFalse();
    assertThat(
            persistence
                .bean(RecordValidationFailureUseCase.class)
                .handle(new RecordValidationFailure(stale))
                .recorded())
        .isFalse();
    assertThat(tasks.getByIdAndTokenIfOwned(current.taskId(), current.token())).isPresent();
    assertThat(count("outbox")).isZero();
    assertThat(count("promotion")).isZero();
    assertThat(jdbc.queryForObject("SELECT technical_failures FROM inbox", Integer.class)).isZero();
  }

  @Test
  void admissionRollsBackInboxAndControlWhenTaskInsertionFails() {
    jdbc.execute(
        "ALTER TABLE worker_task ADD CONSTRAINT reject_validation_test CHECK (kind <> 'VALIDATE_IMAGE')");
    try {
      assertThatThrownBy(() -> persistence.bean(AdmitValidationUseCase.class).handle(command))
          .isInstanceOf(RuntimeException.class);
      assertThat(count("inbox")).isZero();
      assertThat(count("worker_task")).isZero();
      assertThat(count("upload_control")).isZero();
    } finally {
      jdbc.execute("ALTER TABLE worker_task DROP CONSTRAINT reject_validation_test");
    }
  }

  @Test
  void admissionPreservesAnExistingFailureBudgetAndBackoff() {
    persistence.bean(AdmitValidationUseCase.class).handle(command);
    jdbc.update("DELETE FROM worker_task WHERE kind = 'VALIDATE_IMAGE'");
    jdbc.update(
        "UPDATE inbox SET state = 'FAILED', technical_failures = 4, next_attempt_at = statement_timestamp() + INTERVAL '1 hour'");
    assertThat(persistence.bean(AdmitValidationUseCase.class).handle(command).taskCreated())
        .isTrue();
    assertThat(jdbc.queryForObject("SELECT technical_failures FROM worker_task", Integer.class))
        .isEqualTo(4);
    assertThat(
            tasks.claimTasksWithKind(
                Set.of(TaskKind.VALIDATE_IMAGE), 1, "worker", Duration.ofMinutes(2)))
        .isEmpty();
    retryNow();
    when(storage.read(any())).thenThrow(new IllegalStateException("safe-technical-failure"));
    assertThat(handler().validate(command).isTerminal()).isTrue();
    assertThat(jdbc.queryForObject("SELECT state FROM worker_task", String.class))
        .isEqualTo("EXHAUSTED");
    assertThat(jdbc.queryForObject("SELECT technical_failures FROM inbox", Integer.class))
        .isEqualTo(5);
    assertThat(persistence.bean(AdmitValidationUseCase.class).handle(command).taskCreated())
        .isFalse();
    assertThat(count("outbox")).isZero();
  }

  @Test
  void recordingPromotionDoesNotModifyTheReadOnlyUploadAssociation() {
    var logger = (Logger) LoggerFactory.getLogger("org.hibernate.orm.core");
    var logs = new ListAppender<ILoggingEvent>();
    logs.start();
    logger.addAppender(logs);
    try {
      assertThat(handler().validate(command).isTerminal()).isTrue();
      assertThat(logs.list)
          .extracting(ILoggingEvent::getFormattedMessage)
          .noneMatch(
              message -> message.contains("HHH000502") && message.contains("PromotionEntity"));
      assertThat(jdbc.queryForObject("SELECT destination_generation FROM promotion", Long.class))
          .isEqualTo(destination.generation());
    } finally {
      logger.detachAppender(logs);
      logs.stop();
    }
  }

  @Test
  void persistedStatesRoundTripAsEnumsWithoutChangingDatabaseNames() {
    assertThat(handler().validate(command).isTerminal()).isTrue();
    tx.executeWithoutResult(
        status -> {
          assertThat(store.getInbox().findById(command.operationKey()).orElseThrow().getState())
              .isEqualTo(InboxState.COMPLETED);
          assertThat(store.getPromotions().findByUploadId(command.upload().id()))
              .extracting(promotion -> promotion.getState())
              .containsExactly(PromotionState.COPIED);
          var event = store.getOutbox().findByResultKey(command.operationKey()).orElseThrow();
          assertThat(event.getState()).isEqualTo(OutboxState.PENDING);
          assertThat(
                  store
                      .getTasks()
                      .findByTaskKey("outbox:" + event.getEventId())
                      .orElseThrow()
                      .getState())
              .isEqualTo(WorkerTaskState.READY);
        });
    assertThat(jdbc.queryForObject("SELECT state FROM inbox", String.class)).isEqualTo("COMPLETED");
    assertThat(jdbc.queryForObject("SELECT state FROM promotion", String.class))
        .isEqualTo("COPIED");
    assertThat(jdbc.queryForObject("SELECT state FROM outbox", String.class)).isEqualTo("PENDING");
    assertThat(
            jdbc.queryForObject(
                "SELECT state FROM worker_task WHERE kind = 'PUBLISH_OUTBOX'", String.class))
        .isEqualTo("READY");
  }

  @Test
  void completesAndQueuesPublicationAtomicallyBeforeAckAndDeduplicatesDifferentTransportIds() {
    var handler = handler();
    assertThat(handler.validate(command).progress()).isEqualTo(ValidationProgress.TERMINAL);
    assertThat(count("inbox")).isEqualTo(1);
    assertThat(count("outbox")).isEqualTo(1);
    assertThat(count("worker_task")).isEqualTo(2);
    var payload =
        JsonMapper.builder()
            .build()
            .readTree(jdbc.queryForObject("SELECT payload::text FROM outbox", String.class));
    assertThat(payload.get("outcome").asString()).isEqualTo("APPROVED");
    assertThat(payload.get("source_generation").asLong()).isEqualTo(101);
    assertThat(payload.get("validated_generation").asLong()).isEqualTo(202);
    assertThat(payload.get("uploaded_at").asString()).isEqualTo("2026-10-08T12:00:00.123456Z");
    assertThat(Instant.parse(payload.get("validated_at").asString()).getNano() % 1000).isZero();
    String stable = payload.get("event_id").asString();
    assertThat(
            handler
                .validate(new ValidateImage(command.upload(), command.uploadedAt(), "google-2"))
                .progress())
        .isEqualTo(ValidationProgress.TERMINAL);
    assertThat(jdbc.queryForObject("SELECT event_id::text FROM outbox", String.class))
        .isEqualTo(stable);
    verify(storage, times(1)).read(any());
  }

  @Test
  void validationClaimsExcludeOtherWorkersUntilLeaseExpires() {
    persistence.bean(AdmitValidationUseCase.class).handle(command);
    var first =
        tasks
            .claimTasksWithKind(
                Set.of(TaskKind.VALIDATE_IMAGE), 1, "worker-a", Duration.ofMinutes(2))
            .getFirst();
    assertThat(
            tasks.claimTasksWithKind(
                Set.of(TaskKind.VALIDATE_IMAGE), 1, "worker-b", Duration.ofMinutes(2)))
        .isEmpty();
    jdbc.update(
        "UPDATE worker_task SET lease_until = statement_timestamp() - INTERVAL '1 second' WHERE state = 'RUNNING'");
    var second =
        tasks
            .claimTasksWithKind(
                Set.of(TaskKind.VALIDATE_IMAGE), 1, "worker-b", Duration.ofMinutes(2))
            .getFirst();
    assertThat(second.taskId()).isEqualTo(first.taskId());
    assertThat(second.token()).isNotEqualTo(first.token());
    assertThat(tasks.markTaskCompleted(first.taskId(), first.token())).isFalse();
    assertThat(tasks.recordFailure(first.taskId(), first.token())).isFalse();
    assertThat(tasks.markTaskCompleted(second.taskId(), second.token())).isTrue();
  }

  @Test
  void concurrentAdmissionDeduplicatesBothUploadAndSourceUniqueConstraints() throws Exception {
    var ready = new CountDownLatch(8);
    var start = new CountDownLatch(1);
    try (var executor = Executors.newFixedThreadPool(8)) {
      var futures =
          IntStream.range(0, 8)
              .mapToObj(
                  index ->
                      executor.submit(
                          () -> {
                            ready.countDown();
                            start.await(10, TimeUnit.SECONDS);
                            return persistence
                                .bean(AdmitValidationUseCase.class)
                                .handle(command)
                                .taskCreated();
                          }))
              .toList();
      assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
      start.countDown();
      int admitted = 0;
      for (var future : futures) if (future.get(30, TimeUnit.SECONDS)) admitted++;
      assertThat(admitted).isEqualTo(1);
    } finally {
      start.countDown();
    }
    assertThat(count("upload_control")).isEqualTo(1);
    assertThat(count("inbox")).isEqualTo(1);
    assertThat(count("worker_task")).isEqualTo(1);
  }

  @Test
  void rejectsContentOnceWithoutPromotingOrDeleting() {
    when(storage.read(any())).thenReturn(new SourceImage(3, new byte[] {1, 2, 3}));
    assertThat(handler().validate(command).progress()).isEqualTo(ValidationProgress.TERMINAL);
    assertThat(count("promotion")).isZero();
    var result =
        JsonMapper.builder()
            .build()
            .readTree(jdbc.queryForObject("SELECT payload::text FROM outbox", String.class));
    assertThat(result.get("outcome").asString()).isEqualTo("REJECTED");
    assertThat(result.has("validated_bucket")).isFalse();
    assertThat(result.get("reason").asString()).isEqualTo("INVALID_IMAGE_FORMAT");
    handler().validate(command).progress();
    verify(storage, times(1)).read(any());
  }

  @Test
  void excessivePixelCountProducesOneDurableRejectionWithoutPromotion() {
    byte[] image = ImageSamples.image("png");
    ByteBuffer.wrap(image).putInt(16, 4001).putInt(20, 2500);
    var crc = new CRC32();
    crc.update(image, 12, 17);
    ByteBuffer.wrap(image).putInt(29, (int) crc.getValue());
    when(storage.read(any())).thenReturn(new SourceImage(image.length, image));
    assertThat(handler().validate(command).progress()).isEqualTo(ValidationProgress.TERMINAL);
    assertThat(count("promotion")).isZero();
    var result =
        JsonMapper.builder()
            .build()
            .readTree(jdbc.queryForObject("SELECT payload::text FROM outbox", String.class));
    assertThat(result.get("outcome").asString()).isEqualTo("REJECTED");
    assertThat(result.get("reason").asString()).isEqualTo("PIXEL_COUNT_OUT_OF_RANGE");
    assertThat(jdbc.queryForObject("SELECT technical_failures FROM inbox", Integer.class)).isZero();
    handler().validate(command);
    assertThat(count("outbox")).isEqualTo(1);
    verify(storage, times(1)).read(any());
    verify(storage, times(0)).promote(any(), any(), any());
  }

  @Test
  void cancellationDuringCopyPreventsApprovalAndKeepsCopyForStageTwoRecovery() {
    when(storage.promote(any(), any(), any()))
        .thenAnswer(
            invocation -> {
              jdbc.update(
                  "UPDATE upload_control SET deletion_requested_at = statement_timestamp()");
              return destination;
            });
    assertThat(handler().validate(command).progress()).isEqualTo(ValidationProgress.TERMINAL);
    assertThat(count("outbox")).isZero();
    assertThat(jdbc.queryForObject("SELECT state FROM inbox", String.class)).isEqualTo("CANCELLED");
    assertThat(jdbc.queryForObject("SELECT destination_generation FROM promotion", Long.class))
        .isEqualTo(202);
  }

  @Test
  void cancellationBeforePromotionAndAfterApprovalDoNotCreateContradictoryResults() {
    repository.prepare(command);
    jdbc.update("UPDATE upload_control SET deletion_requested_at = statement_timestamp()");
    assertThat(repository.beginPromotion(command, "validated-bucket")).isEmpty();
    assertThat(handler().validate(command).progress()).isEqualTo(ValidationProgress.TERMINAL);
    assertThat(count("promotion")).isZero();
    assertThat(count("outbox")).isZero();

    setup();
    handler().validate(command).progress();
    String result = jdbc.queryForObject("SELECT result::text FROM inbox", String.class);
    jdbc.update("UPDATE upload_control SET deletion_requested_at = statement_timestamp()");
    handler().validate(command).progress();
    assertThat(jdbc.queryForObject("SELECT result::text FROM inbox", String.class))
        .isEqualTo(result);
    assertThat(count("outbox")).isEqualTo(1);
  }

  @Test
  void crashAfterCopyKeepsUncertaintyAndReentryConsolidatesExistingDestination() {
    repository = spy(repository);
    doThrow(new IllegalStateException("database unavailable"))
        .doCallRealMethod()
        .when(repository)
        .copied(any(), any());
    assertThat(handler().validate(command).progress()).isEqualTo(ValidationProgress.RETRY);
    assertThat(jdbc.queryForObject("SELECT state FROM promotion", String.class))
        .isEqualTo("UNCERTAIN");
    assertThat(count("outbox")).isZero();
    retryNow();
    assertThat(handler().validate(command).progress()).isEqualTo(ValidationProgress.TERMINAL);
    assertThat(count("promotion")).isEqualTo(2);
    assertThat(count("outbox")).isEqualTo(1);
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM promotion WHERE state = 'UNCERTAIN'", Integer.class))
        .isEqualTo(1);
  }

  @Test
  void technicalFailuresHaveDurableBackoffAndStopAfterFiveWithoutRejecting() {
    when(storage.read(any())).thenThrow(new IllegalStateException("network unavailable"));
    for (int i = 1; i <= 5; i++) {
      retryNow();
      assertThat(handler().validate(command).progress())
          .isEqualTo(i == 5 ? ValidationProgress.TERMINAL : ValidationProgress.RETRY);
      assertThat(jdbc.queryForObject("SELECT technical_failures FROM inbox", Integer.class))
          .isEqualTo(i);
      Instant next =
          jdbc.queryForObject(
              "SELECT next_attempt_at FROM inbox", (rs, row) -> rs.getTimestamp(1).toInstant());
      Instant failure =
          jdbc.queryForObject(
              "SELECT last_failure_at FROM worker_task WHERE kind = 'VALIDATE_IMAGE'",
              (rs, row) -> rs.getTimestamp(1).toInstant());
      assertThat(next).isEqualTo(failure.plusSeconds(10L << (i - 1)));
      // Probar exclusión por backoff independientemente de pausas del host entre consultas.
      jdbc.update("UPDATE inbox SET next_attempt_at = statement_timestamp() + INTERVAL '1 day'");
      jdbc.update(
          "UPDATE worker_task SET next_attempt_at = statement_timestamp() + INTERVAL '1 day' WHERE kind = 'VALIDATE_IMAGE' AND state = 'READY'");
      handler().validate(command).progress();
      assertThat(jdbc.queryForObject("SELECT technical_failures FROM inbox", Integer.class))
          .isEqualTo(i);
    }
    assertThat(count("outbox")).isZero();
    verify(storage, times(5)).read(any());
  }

  @Test
  void rejectsChangedIdentityAndPreservesMalformedAuditIdempotently() {
    handler().validate(command).progress();
    assertThatThrownBy(
            () ->
                repository.prepare(
                    new ValidateImage(
                        command.upload(), command.uploadedAt().plusSeconds(1), "other")))
        .isInstanceOf(MessageConflict.class);
    var different =
        new ImageUpload(
            command.upload().id(),
            new ObjectVersion("pending-bucket", command.upload().source().object(), 102));
    assertThatThrownBy(
            () -> repository.prepare(new ValidateImage(different, command.uploadedAt(), "other")))
        .isInstanceOf(MessageConflict.class);
    repository.malformed("invalid", "only-a-fingerprint");
    repository.malformed("invalid", "only-a-fingerprint");
    assertThat(count("inbox")).isEqualTo(2);
    assertThat(count("outbox")).isEqualTo(1);
  }

  @Test
  void resultTransactionRollsBackIfOutboxCannotBeInserted() {
    repository.prepare(command);
    var promotion = repository.beginPromotion(command, "validated-bucket").orElseThrow();
    repository.copied(promotion, destination);
    jdbc.update(
        "INSERT INTO outbox(event_id,result_key,event_type,exchange_name,routing_key,payload) VALUES (?,?,?,?,?,?::jsonb)",
        UUID.randomUUID(),
        command.operationKey(),
        "existing",
        "avatar.events",
        "avatar.validated.v1",
        "{}");
    assertThatThrownBy(
            () ->
                repository.complete(
                    command,
                    ImageValidation.approved(UploadKind.AVATAR, "image/png", image.size()),
                    Optional.of(destination)))
        .isInstanceOf(RuntimeException.class);
    assertThat(count("inbox")).isEqualTo(1);
    assertThat(count("worker_task")).isEqualTo(1);
  }

  @Test
  void confirmationRollsBackTaskCompletionWhenTheOutboxUpdateDoesNotApply() {
    handler().validate(command);
    publicationDue();
    var claim =
        tasks
            .claimTasksWithKind(Set.of(TaskKind.PUBLISH_OUTBOX), 1, "worker", Duration.ofHours(1))
            .getFirst();
    var payloads = persistence.bean(PayloadService.class);
    var entry =
        outbox.findById(payloads.getUuidFromPayload(claim.payload(), "event_id")).orElseThrow();
    var unavailable = mock(OutboxRepository.class);
    when(unavailable.findById(entry.eventId())).thenReturn(Optional.of(entry));
    when(unavailable.markEntrySent(entry)).thenReturn(false);
    var confirm =
        new ConfirmPublicationHandlerImpl(
            tasks, unavailable, new TransactionUtilities(tx), payloads);
    assertThatThrownBy(() -> confirm.handle(new ConfirmPublication(claim)))
        .isInstanceOf(MissingOutboxEvent.class);
    assertThat(tasks.getById(claim.taskId()).orElseThrow().state())
        .isEqualTo(WorkerTaskState.RUNNING);
    assertThat(outbox.findById(entry.eventId()).orElseThrow().state())
        .isEqualTo(OutboxState.PENDING);
  }

  @Test
  void markingSentUsesStoredStateAndNeverRevivesAnExhaustedEvent() {
    handler().validate(command);
    var eventId = jdbc.queryForObject("SELECT event_id FROM outbox", UUID.class);
    var pending = outbox.findById(eventId).orElseThrow();
    tx.executeWithoutResult(
        status -> {
          assertThat(outbox.markEntrySent(pending)).isTrue();
          assertThat(outbox.markEntrySent(pending)).isTrue();
        });
    var sent = outbox.findById(eventId).orElseThrow();
    jdbc.update(
        "UPDATE outbox SET state = 'EXHAUSTED', sent_at = NULL WHERE event_id = ?", eventId);
    assertThatThrownBy(() -> tx.executeWithoutResult(status -> outbox.markEntrySent(sent)))
        .isInstanceOf(MissingOutboxEvent.class);
    assertThat(outbox.findById(eventId).orElseThrow().state()).isEqualTo(OutboxState.EXHAUSTED);
  }

  @Test
  void publicationIsMarkedSentOnlyAfterConfirmationAndWithCurrentLease() {
    var validation = handler().validate(command);
    assertThat(validation.progress())
        .as(
            "validation setup: tasks=%s; inbox=%s",
            jdbc.queryForList("SELECT kind,state,technical_failures FROM worker_task"),
            jdbc.queryForList("SELECT state,technical_failures FROM inbox"))
        .isEqualTo(ValidationProgress.TERMINAL);
    var publisher = mock(EventPublisher.class);
    var service = publicationService(publisher);
    publicationDue();
    var claims = service.claimAvailable(1, "worker-a", Duration.ofHours(1)).claims();
    assertThat(claims)
        .as(
            "publication setup: %s",
            jdbc.queryForList(
                "SELECT kind,state,technical_failures,lease_owner,next_attempt_at FROM worker_task"))
        .hasSize(1);
    var claim = claims.getFirst();
    var event = pendingEvent(claim).orElseThrow();
    assertThat(service.publish(claim).confirmed()).isTrue();
    verify(publisher).publish(event);
    assertThat(jdbc.queryForObject("SELECT state FROM outbox", String.class)).isEqualTo("SENT");
    assertThat(
            jdbc.queryForObject(
                "SELECT state FROM worker_task WHERE kind = 'PUBLISH_OUTBOX'", String.class))
        .isEqualTo("COMPLETED");
    assertThat(confirmPublication(claim)).isFalse();
  }

  @Test
  void publicationRecoversAfterExhaustingTheImmediateRetries() {
    handler().validate(command).progress();
    String stable = jdbc.queryForObject("SELECT payload::text FROM outbox", String.class);
    var publisher = mock(EventPublisher.class);
    doThrow(new IllegalStateException("broker unavailable")).when(publisher).publish(any());
    var service = publicationService(publisher);
    for (int i = 0; i < 5; i++) {
      publicationDue();
      var claim =
          tasks
              .claimTasksWithKind(Set.of(TaskKind.PUBLISH_OUTBOX), 1, "worker", Duration.ofHours(1))
              .getFirst();
      service.publish(claim);
      assertThat(jdbc.queryForObject("SELECT payload::text FROM outbox", String.class))
          .isEqualTo(stable);
    }
    assertThat(jdbc.queryForObject("SELECT state FROM outbox", String.class)).isEqualTo("PENDING");
    assertThat(
            tasks.claimTasksWithKind(
                Set.of(TaskKind.PUBLISH_OUTBOX), 1, "worker", Duration.ofMinutes(2)))
        .isEmpty();

    publicationDue();
    var recovered =
        tasks
            .claimRecoveryTask(
                TaskKind.PUBLISH_OUTBOX,
                jdbc.queryForObject("SELECT now()", java.sql.Timestamp.class).toInstant(),
                "recovery",
                Duration.ofMinutes(2))
            .orElseThrow();
    assertThat(service.publish(recovered).retryDelay()).contains(Duration.ofSeconds(10));
    assertThat(tasks.getById(recovered.taskId()).orElseThrow().technicalFailures()).isEqualTo(1);

    doNothing().when(publisher).publish(any());
    publicationDue();
    var retried =
        tasks
            .claimTask(recovered.taskId(), TaskKind.PUBLISH_OUTBOX, "worker", Duration.ofMinutes(2))
            .orElseThrow();
    assertThat(service.publish(retried).confirmed()).isTrue();
    assertThat(jdbc.queryForObject("SELECT state FROM outbox", String.class)).isEqualTo("SENT");
    assertThat(jdbc.queryForObject("SELECT payload::text FROM outbox", String.class))
        .isEqualTo(stable);
  }

  @Test
  void migrationRecoversAnAlreadyExhaustedPublication() {
    handler().validate(command);
    var eventId = jdbc.queryForObject("SELECT event_id FROM outbox", UUID.class);
    var taskId =
        jdbc.queryForObject(
            "SELECT task_id FROM worker_task WHERE kind = 'PUBLISH_OUTBOX'", UUID.class);
    jdbc.update("UPDATE outbox SET state = 'EXHAUSTED' WHERE event_id = ?", eventId);
    jdbc.update(
        "UPDATE worker_task SET state = 'EXHAUSTED', technical_failures = 5 WHERE task_id = ?",
        taskId);

    new ResourceDatabasePopulator(
            new ClassPathResource("db/migration/V18__recover_exhausted_outbox.sql"))
        .execute(jdbc.getDataSource());

    assertThat(outbox.findById(eventId).orElseThrow().state()).isEqualTo(OutboxState.PENDING);
    var reactivated = tasks.getById(taskId).orElseThrow();
    assertThat(reactivated.state()).isEqualTo(WorkerTaskState.READY);
    assertThat(reactivated.technicalFailures()).isEqualTo(5);
  }

  @Test
  void stalePublisherCannotMarkSentAndMissingEventRollsBackTaskCompletion() {
    handler().validate(command).progress();
    publicationDue();
    var claim =
        tasks
            .claimTasksWithKind(Set.of(TaskKind.PUBLISH_OUTBOX), 1, "old", Duration.ofHours(1))
            .getFirst();
    jdbc.update(
        "UPDATE worker_task SET lease_until = statement_timestamp() - INTERVAL '1 second' WHERE state = 'RUNNING'");
    assertThat(pendingEvent(claim)).isEmpty();
    assertThat(confirmPublication(claim)).isFalse();
    var current =
        tasks
            .claimTasksWithKind(Set.of(TaskKind.PUBLISH_OUTBOX), 1, "new", Duration.ofHours(1))
            .getFirst();
    assertThat(confirmPublication(claim)).isFalse();
    assertThat(pendingEvent(current)).isPresent();
    jdbc.update("DELETE FROM outbox");
    assertThatThrownBy(() -> confirmPublication(current)).isInstanceOf(IllegalStateException.class);
    assertThat(
            jdbc.queryForObject(
                "SELECT state FROM worker_task WHERE kind = 'PUBLISH_OUTBOX'", String.class))
        .isEqualTo("RUNNING");
  }

  @Test
  void firstTerminalResultWinsEvenIfAnotherWorkerProposesTheOppositeResult() {
    repository.prepare(command);
    var promotion = repository.beginPromotion(command, "validated-bucket").orElseThrow();
    repository.copied(promotion, destination);
    assertThat(
            repository.complete(
                command,
                ImageValidation.approved(UploadKind.AVATAR, "image/png", image.size()),
                Optional.of(destination)))
        .isTrue();
    var first = jdbc.queryForObject("SELECT payload::text FROM outbox", String.class);

    assertThat(
            repository.complete(
                command,
                ImageValidation.rejected("INVALID_IMAGE_FORMAT", image.size()),
                Optional.empty()))
        .isFalse();

    assertThat(jdbc.queryForObject("SELECT payload::text FROM outbox", String.class))
        .isEqualTo(first);
    assertThat(count("outbox")).isEqualTo(1);
    assertThat(count("worker_task")).isEqualTo(2);
  }

  @Test
  void componentGraphSupportsValidationWithoutDeletionAndDeletionWithoutValidation() {
    try (var validationOnly = new JpaPersistenceFixture(jdbc.getDataSource(), true, false)) {
      assertThat(validationOnly.bean(ImageValidationApplicationService.class)).isNotNull();
      assertThatThrownBy(() -> validationOnly.bean(ImageDeletionApplicationService.class))
          .isInstanceOf(org.springframework.beans.factory.NoSuchBeanDefinitionException.class);
    }
    try (var deletionOnly = new JpaPersistenceFixture(jdbc.getDataSource(), false, true)) {
      assertThat(deletionOnly.bean(ImageDeletionApplicationService.class)).isNotNull();
      assertThatThrownBy(() -> deletionOnly.bean(ImageValidationApplicationService.class))
          .isInstanceOf(org.springframework.beans.factory.NoSuchBeanDefinitionException.class);
    }
  }

  @Test
  void lostAckAfterCommitReentersThroughReceiverWithoutRepeatingImageWork() {
    var receiver =
        new PubSubValidationReceiver(
            new GcsEventDecoder(JsonMapper.builder().build(), "pending-bucket"),
            new ImageValidationAdapterServiceImpl(handler()));
    var source = command.upload().source();
    var message =
        com.google.pubsub.v1.PubsubMessage.newBuilder()
            .setMessageId("first-delivery")
            .putAttributes("eventType", "OBJECT_FINALIZE")
            .putAttributes("payloadFormat", "JSON_API_V1")
            .putAttributes("bucketId", source.bucket())
            .putAttributes("objectId", source.object())
            .putAttributes("objectGeneration", Long.toString(source.generation()))
            .setData(
                com.google.protobuf.ByteString.copyFromUtf8(
                    JsonMapper.builder()
                        .build()
                        .writeValueAsString(
                            Map.of(
                                "bucket",
                                source.bucket(),
                                "name",
                                source.object(),
                                "generation",
                                Long.toString(source.generation()),
                                "timeCreated",
                                command.uploadedAt().toString()))))
            .build();
    var lost = mock(com.google.cloud.pubsub.v1.AckReplyConsumer.class);
    Mockito.doAnswer(
            invocation -> {
              assertThat(count("outbox")).isZero();
              assertThat(count("worker_task")).isEqualTo(1);
              throw new IllegalStateException("safe-lost-ack");
            })
        .when(lost)
        .ack();
    receiver.receiveMessage(message, lost);
    verify(lost).nack();
    handler().validate(command);
    var delivered = mock(com.google.cloud.pubsub.v1.AckReplyConsumer.class);
    receiver.receiveMessage(message.toBuilder().setMessageId("redelivery").build(), delivered);
    verify(delivered).ack();
    verify(storage, times(1)).read(source);
    assertThat(count("outbox")).isEqualTo(1);
  }

  private ImageValidationApplicationService handler() {
    return handler(storage);
  }

  private ImageValidationApplicationService handler(ImageStorage imageStorage) {
    var log = mock(WorkflowLog.class);
    var finalize =
        new FinalizeValidationUseCaseImpl(
            input ->
                new MutationResult(
                    repository.complete(input.validation(), input.result(), input.destination())),
            log);
    var validate =
        new ValidateImageUseCaseImpl(
            input -> new ValidationResult(repository.prepare(input.validation())),
            input ->
                new PromotionResult(
                    repository.beginPromotion(input.validation(), input.destinationBucket())),
            input -> {
              repository.copied(input.promotionId(), input.destination());
              return new CommandCompletedResult();
            },
            input -> repository.failed(input.validation()),
            finalize,
            imageStorage,
            new StructuralImageInspector(TestVaults.config("pending", "validated")),
            TestVaults.config(properties().pendingBucket(), properties().validatedBucket()),
            log);
    return new ImageValidationApplicationServiceImpl(
        validate,
        repository::malformed,
        persistence.bean(AdmitValidationUseCase.class),
        Optional.empty());
  }

  private OutboxPublicationApplicationService publicationService(EventPublisher publisher) {
    var log = new Slf4jWorkflowLog();
    var transaction = new TransactionUtilities(tx);
    return new OutboxPublicationApplicationServiceImpl(
        new ClaimPublicationTasksUseCaseImpl(new ClaimPublicationTasksHandlerImpl(tasks)),
        new PublishPendingEventUseCaseImpl(
            persistence.bean(FindPendingEventHandler.class),
            publisher,
            new ConfirmPublicationUseCaseImpl(
                persistence.bean(ConfirmPublicationHandler.class), log, transaction),
            persistence.bean(RecordPublicationFailureHandler.class),
            log),
        Optional.empty());
  }

  private Optional<PendingEvent> pendingEvent(TaskClaim claim) {
    return persistence
        .bean(FindPendingEventHandler.class)
        .handle(new FindPendingEvent(claim))
        .event();
  }

  private boolean confirmPublication(TaskClaim claim) {
    return persistence
        .bean(ConfirmPublicationHandler.class)
        .handle(new ConfirmPublication(claim))
        .applied();
  }

  private static ValidationProperties properties() {
    return new ValidationProperties(
        "pending-bucket", "validated-bucket", 2, Duration.ofMinutes(2), Duration.ofSeconds(10));
  }

  private static int count(String table) {
    return jdbc.queryForObject("SELECT count(*) FROM " + table, Integer.class);
  }

  private static void retryNow() {
    jdbc.update("UPDATE inbox SET next_attempt_at = NULL");
    jdbc.update(
        "UPDATE worker_task SET next_attempt_at = scheduled_at WHERE kind = 'VALIDATE_IMAGE' AND state = 'READY'");
    // scheduled_at es inmutable: esperar a que el reloj de la base alcance esa fecha.
    Awaitility.await()
        .atMost(Duration.ofSeconds(5))
        .until(
            () ->
                Boolean.TRUE.equals(
                    jdbc.queryForObject(
                        "SELECT COALESCE(bool_and(next_attempt_at <= statement_timestamp()), true) FROM worker_task WHERE kind = 'VALIDATE_IMAGE' AND state = 'READY'",
                        Boolean.class)));
  }

  private static void publicationDue() {
    jdbc.update(
        """
        UPDATE worker_task SET scheduled_at = statement_timestamp() - INTERVAL '1 day',
          next_attempt_at = statement_timestamp() - INTERVAL '1 day'
        WHERE kind = 'PUBLISH_OUTBOX' AND state = 'READY'
        """);
  }
}
