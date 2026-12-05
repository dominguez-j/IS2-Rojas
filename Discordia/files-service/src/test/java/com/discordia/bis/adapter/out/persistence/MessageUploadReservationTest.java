package com.discordia.bis.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.discordia.bis.adapter.exception.PublicationNotConfirmed;
import com.discordia.bis.adapter.out.persistence.repository.WorkerTaskJpaRepository;
import com.discordia.bis.application.exception.AttachmentDownloadRejected;
import com.discordia.bis.application.exception.AttachmentDownloadRejected.Reason;
import com.discordia.bis.application.exception.ExpiredMessageUploadReservation;
import com.discordia.bis.application.exception.MessageConflict;
import com.discordia.bis.application.exception.MessageUploadSigningFailure;
import com.discordia.bis.application.model.MessageUploadReservation;
import com.discordia.bis.application.model.valueObject.AttachmentClosureResult;
import com.discordia.bis.application.model.valueObject.LinkedAttachmentDeletion;
import com.discordia.bis.application.model.valueObject.MessageUploadDestination;
import com.discordia.bis.application.model.valueObject.MessageUploadFinalization;
import com.discordia.bis.application.model.valueObject.MessageUploadStatus;
import com.discordia.bis.application.model.valueObject.OutboxState;
import com.discordia.bis.application.model.valueObject.PendingEvent;
import com.discordia.bis.application.model.valueObject.TaskKind;
import com.discordia.bis.application.port.out.AttachmentCleanupDispatch;
import com.discordia.bis.application.port.out.AttachmentCleanupDispatchRepository;
import com.discordia.bis.application.port.out.AttachmentCleanupExecutionRepository;
import com.discordia.bis.application.port.out.AttachmentCleanupSignalPublisher;
import com.discordia.bis.application.port.out.AttachmentCleanupStorage;
import com.discordia.bis.application.port.out.AttachmentCleanupStorage.LiveObject;
import com.discordia.bis.application.port.out.ConfigVault;
import com.discordia.bis.application.port.out.ContractVault;
import com.discordia.bis.application.port.out.EventPublisher;
import com.discordia.bis.application.port.out.LinkedAttachmentDeletionRepository;
import com.discordia.bis.application.port.out.MessageAttachmentAuthorities;
import com.discordia.bis.application.port.out.MessageAttachmentDownloadSigner;
import com.discordia.bis.application.port.out.MessageUploadReservationRepository;
import com.discordia.bis.application.port.out.OutboxRepository;
import com.discordia.bis.application.port.out.TaskRepository;
import com.discordia.bis.application.port.out.TransactionManager;
import com.discordia.bis.application.result.MessageUploadConfirmationResult;
import com.discordia.bis.application.result.MessageUploadGrant;
import com.discordia.bis.application.usecase.messageUpload.cleanup.AcceptAttachmentClosureUseCase;
import com.discordia.bis.application.usecase.messageUpload.cleanup.AcceptAttachmentClosureUseCaseImpl;
import com.discordia.bis.application.usecase.messageUpload.cleanup.DispatchAttachmentCleanupUseCase;
import com.discordia.bis.application.usecase.messageUpload.cleanup.ExecuteAttachmentCleanupUseCase;
import com.discordia.bis.application.usecase.messageUpload.cleanup.ExecuteAttachmentCleanupUseCaseImpl;
import com.discordia.bis.application.usecase.messageUpload.cleanup.LinkedAttachmentDeletionUseCase;
import com.discordia.bis.application.usecase.messageUpload.cleanup.RecoverAttachmentCleanupUseCase;
import com.discordia.bis.application.usecase.messageUpload.confirm.ConfirmMessageUploadUseCase;
import com.discordia.bis.application.usecase.messageUpload.download.DownloadMessageAttachmentUseCase;
import com.discordia.bis.application.usecase.messageUpload.prepare.PrepareMessageUploadUseCase;
import com.discordia.bis.application.usecase.messageUpload.readStatus.ReadMessageUploadStatusUseCase;
import com.discordia.bis.application.usecase.messageUpload.replay.ReplayMessageUploadConfirmationUseCase;
import com.discordia.bis.application.usecase.messageUpload.reserve.ReserveMessageUploadUseCase;
import com.discordia.bis.application.usecase.outbox.publishPendingEvent.PublishPendingEventUseCase;
import com.discordia.bis.domain.model.valueObject.ObjectVersion;
import com.google.cloud.storage.StorageException;
import java.net.URI;
import java.sql.DriverManager;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.json.JsonMapper;

class MessageUploadReservationTest {
  private static final PostgresFixture POSTGRES = new PostgresFixture();
  private static final String ACTOR = "lucia";
  private static final String FILE = "informe.pdf";
  private static final MessageUploadDestination DM =
      new MessageUploadDestination(Optional.empty(), UUID.randomUUID());
  private static JpaPersistenceFixture persistence;
  private static ReserveMessageUploadUseCase reserve;
  private static ConfirmMessageUploadUseCase confirm;
  private static ReadMessageUploadStatusUseCase status;

  @Test
  void concurrentReplaysReopenOnePublicationAndConserveTheStoredEvent() throws Exception {
    var upload = reserve.reserve(ACTOR, UUID.randomUUID(), DM, FILE);
    var id = upload.uploadId();
    var outbox = persistence.bean(OutboxRepository.class);
    var tasks = persistence.bean(TaskRepository.class);
    var replay = persistence.bean(ReplayMessageUploadConfirmationUseCase.class);
    var publish = persistence.bean(PublishPendingEventUseCase.class);
    var publisher = persistence.bean(EventPublisher.class);
    reset(publisher);

    confirm.handle(finalization("message-files", upload.objectKey(), 57, Instant.now()));
    var original = outbox.findById(id).orElseThrow();
    var task =
        persistence.bean(WorkerTaskJpaRepository.class).findByTaskKey("outbox:" + id).orElseThrow();
    replay.handle(id);
    assertThat(
            publish
                .handle(
                    tasks
                        .claimTask(
                            task.getTaskId(),
                            TaskKind.PUBLISH_OUTBOX,
                            "test",
                            Duration.ofMinutes(2))
                        .orElseThrow())
                .confirmed())
        .isTrue();

    var barrier = new CyclicBarrier(2);
    try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
      var first =
          executor.submit(
              () -> {
                barrier.await();
                replay.handle(id);
                return true;
              });
      var second =
          executor.submit(
              () -> {
                barrier.await();
                replay.handle(id);
                return true;
              });
      assertThat(first.get(10, TimeUnit.SECONDS)).isTrue();
      assertThat(second.get(10, TimeUnit.SECONDS)).isTrue();
    }
    assertThat(outbox.findById(id)).contains(original);

    try (var connection =
            DriverManager.getConnection(
                POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
        var statement =
            connection.prepareStatement("SELECT task_id FROM worker_task WHERE task_key LIKE ?")) {
      statement.setString(1, "outbox:" + id + ":replay:%");
      try (var rows = statement.executeQuery()) {
        assertThat(rows.next()).isTrue();
        var replayTask = rows.getObject(1, UUID.class);
        assertThat(rows.next()).isFalse();
        assertThat(
                publish
                    .handle(
                        tasks
                            .claimTask(
                                replayTask, TaskKind.PUBLISH_OUTBOX, "test", Duration.ofMinutes(2))
                            .orElseThrow())
                    .confirmed())
            .isTrue();
      }
    }
    verify(publisher, times(2))
        .publish(
            new PendingEvent(
                id,
                original.eventType(),
                original.exchangeName(),
                original.routingKey(),
                original.payload()));
    reset(publisher);
  }

  @Test
  void replayIsSilentWhilePendingOrUnknownAndPublishesClosedAfterClosure() {
    var upload = reserve.reserve(ACTOR, UUID.randomUUID(), DM, FILE);
    var id = upload.uploadId();
    var replay = persistence.bean(ReplayMessageUploadConfirmationUseCase.class);
    var publisher = persistence.bean(EventPublisher.class);
    reset(publisher);
    replay.handle(UUID.randomUUID());
    replay.handle(id);
    verifyNoInteractions(publisher);

    confirm.handle(finalization("message-files", upload.objectKey(), 57, Instant.now()));
    var outbox = persistence.bean(OutboxRepository.class);
    var original = outbox.findById(id).orElseThrow();
    var transactions = persistence.bean(TransactionManager.class);
    var reservations = persistence.bean(MessageUploadReservationRepository.class);
    transactions.mutate(() -> reservations.close(id));
    replay.handle(id);

    var captured = ArgumentCaptor.forClass(PendingEvent.class);
    verify(publisher).publish(captured.capture());
    var reply = captured.getValue();
    assertThat(reply.id()).isEqualTo(id);
    assertThat(reply.type()).isEqualTo(ContractVault.ATTACHMENT_REPLAY_CLOSED_EVENT);
    var payload = JsonMapper.builder().build().readTree(reply.payload());
    assertThat(payload.path("upload_id").asString()).isEqualTo(id.toString());
    assertThat(outbox.findById(id)).contains(original);
    reset(publisher);
  }

  @Test
  void attachmentConfirmationAndItsOutboxAndTaskRollBackTogether() {
    var upload = reserve.reserve(ACTOR, UUID.randomUUID(), DM, FILE);
    var id = upload.uploadId();
    var event = finalization("message-files", upload.objectKey(), 42, Instant.now());
    var transactions = persistence.bean(TransactionManager.class);
    var outbox = persistence.bean(OutboxRepository.class);
    var tasks = persistence.bean(WorkerTaskJpaRepository.class);

    assertThatThrownBy(
            () ->
                transactions.mutate(
                    () -> {
                      assertThat(confirm.handle(event))
                          .isEqualTo(MessageUploadConfirmationResult.CONFIRMED);
                      assertThat(outbox.findById(id)).isPresent();
                      assertThat(tasks.findByTaskKey("outbox:" + id)).isPresent();
                      throw new IllegalStateException("force rollback");
                    }))
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("force rollback");

    assertThat(status.handle(id, ACTOR)).contains(MessageUploadStatus.PENDING);
    assertThat(outbox.findById(id)).isEmpty();
    assertThat(tasks.findByTaskKey("outbox:" + id)).isEmpty();
  }

  @Test
  void retriesDurableAttachmentConfirmationWithOriginalIdentityAndPayload() throws Exception {
    var upload = reserve.reserve(ACTOR, UUID.randomUUID(), DM, FILE);
    var id = upload.uploadId();
    long generation = 12345678901234567L;
    var event = finalization("message-files", upload.objectKey(), generation, Instant.now());
    var outbox = persistence.bean(OutboxRepository.class);
    var tasks = persistence.bean(TaskRepository.class);
    var publisher = persistence.bean(EventPublisher.class);
    var publish = persistence.bean(PublishPendingEventUseCase.class);
    reset(publisher);
    doThrow(new PublicationNotConfirmed("UNROUTABLE", null))
        .doThrow(new PublicationNotConfirmed("CONFIRMATION_TIMEOUT", null))
        .doNothing()
        .when(publisher)
        .publish(any());

    assertThat(confirm.handle(event)).isEqualTo(MessageUploadConfirmationResult.CONFIRMED);
    var first = outbox.findById(id).orElseThrow();
    var task =
        persistence.bean(WorkerTaskJpaRepository.class).findByTaskKey("outbox:" + id).orElseThrow();
    assertThat(confirm.handle(event)).isEqualTo(MessageUploadConfirmationResult.DUPLICATE);
    assertThat(outbox.findById(id)).contains(first);
    assertThat(first.eventType()).isEqualTo(ContractVault.ATTACHMENT_CONFIRMATION_EVENT);
    assertThat(first.exchangeName()).isEqualTo(ContractVault.ATTACHMENT_CONFIRMATION_EXCHANGE);
    assertThat(first.routingKey()).isEqualTo(ContractVault.ATTACHMENT_CONFIRMATION_ROUTE);
    var payload = JsonMapper.builder().build().readTree(first.payload());
    assertThat(payload.path("event_id").asString()).isEqualTo(id.toString());
    assertThat(payload.path("upload_id").asString()).isEqualTo(id.toString());
    assertThat(payload.path("generation").asLong()).isEqualTo(generation);
    assertThat(payload.path("confirmed_at").asString()).isEqualTo(first.createdAt().toString());
    verifyNoInteractions(publisher);

    for (int attempt = 1; attempt <= 3; attempt++) {
      updateReservation(
          "UPDATE worker_task SET next_attempt_at = statement_timestamp() WHERE task_id = ?",
          task.getTaskId());
      var claim =
          tasks
              .claimTask(task.getTaskId(), TaskKind.PUBLISH_OUTBOX, "test", Duration.ofMinutes(2))
              .orElseThrow();
      assertThat(publish.handle(claim).confirmed()).isEqualTo(attempt == 3);
      if (attempt < 3) assertThat(outbox.findById(id)).contains(first);
    }
    assertThat(outbox.findById(id).orElseThrow().state()).isEqualTo(OutboxState.SENT);
    verify(publisher, times(3))
        .publish(
            new PendingEvent(
                id, first.eventType(), first.exchangeName(), first.routingKey(), first.payload()));
    reset(publisher);
  }

  @Test
  void cleanupConsumesClosureThenDeletesVerifiedAndLateGenerations() throws Exception {
    var storage = mock(AttachmentCleanupStorage.class);
    var publisher = mock(AttachmentCleanupSignalPublisher.class);
    var useCase = cleanup(storage, publisher);
    var reservation = reserve.reserve(ACTOR, UUID.randomUUID(), DM, FILE);
    var id = reservation.uploadId();

    useCase.execute(id);
    verifyNoInteractions(storage);
    makeCleanupDue(id);
    useCase.execute(id);
    verify(publisher).requestClosure(eq(reservation), any(Instant.class));
    verifyNoInteractions(storage);

    var generation = finalization("message-files", reservation.objectKey(), 42, Instant.now());
    assertThat(confirm.handle(generation)).isEqualTo(MessageUploadConfirmationResult.CONFIRMED);
    useCase.acceptClosure(id, AttachmentClosureResult.CLOSED);
    existingFence(storage, reservation);
    assertThat(status.handle(id, ACTOR)).contains(MessageUploadStatus.CLOSED);
    useCase.execute(id);
    useCase.acceptClosure(id, AttachmentClosureResult.CLOSED);
    useCase.execute(id);
    verify(storage).delete(generation.object());

    var late = finalization("message-files", reservation.objectKey(), 43, Instant.now());
    assertThat(confirm.handle(late)).isEqualTo(MessageUploadConfirmationResult.CLOSED);
    useCase.execute(id);
    confirm.handle(late);
    useCase.execute(id);
    verify(storage).delete(late.object());
  }

  @Test
  void onlyAClosedUnconfirmedUploadCanDiscoverAndDeleteAnObject() throws Exception {
    var storage = mock(AttachmentCleanupStorage.class);
    var useCase = cleanup(storage, mock(AttachmentCleanupSignalPublisher.class));
    var linked = reserve.reserve(ACTOR, UUID.randomUUID(), DM, FILE);
    makeCleanupDue(linked.uploadId());
    useCase.acceptClosure(linked.uploadId(), AttachmentClosureResult.LINKED);
    useCase.acceptClosure(linked.uploadId(), AttachmentClosureResult.CLOSED);
    useCase.execute(linked.uploadId());
    assertThat(status.handle(linked.uploadId(), ACTOR)).contains(MessageUploadStatus.PENDING);
    verifyNoInteractions(storage);

    var abandoned = reserve.reserve(ACTOR, UUID.randomUUID(), DM, FILE);
    makeCleanupDue(abandoned.uploadId());
    useCase.acceptClosure(abandoned.uploadId(), AttachmentClosureResult.CLOSED);
    when(storage.observe("message-files", abandoned.objectKey(), abandoned.uploadId()))
        .thenReturn(Optional.of(new LiveObject(81, false)), Optional.of(new LiveObject(82, true)));
    when(storage.installFence(
            "message-files", abandoned.objectKey(), abandoned.uploadId(), OptionalLong.of(81)))
        .thenReturn(82L);
    useCase.execute(abandoned.uploadId());
    useCase.execute(abandoned.uploadId());
    verify(storage).delete(new ObjectVersion("message-files", abandoned.objectKey(), 81));
  }

  @Test
  void cleanupReobservesAfterAPutWinsAndRetainsTheObservedGenerationAfterAnUncertainWrite()
      throws Exception {
    var storage = mock(AttachmentCleanupStorage.class);
    var useCase = cleanup(storage, mock(AttachmentCleanupSignalPublisher.class));
    var upload = reserve.reserve(ACTOR, UUID.randomUUID(), DM, FILE);
    var id = upload.uploadId();
    var key = upload.objectKey();
    makeCleanupDue(id);
    useCase.acceptClosure(id, AttachmentClosureResult.CLOSED);

    when(storage.observe("message-files", key, id))
        .thenReturn(
            Optional.empty(),
            Optional.of(new LiveObject(81, false)),
            Optional.of(new LiveObject(82, true)));
    when(storage.installFence("message-files", key, id, OptionalLong.empty()))
        .thenThrow(new StorageException(412, "upload won"));
    when(storage.installFence("message-files", key, id, OptionalLong.of(81)))
        .thenThrow(new StorageException(503, "marker write outcome unknown"));

    for (int attempt = 0; attempt < 3; attempt++) {
      updateReservation(
          "UPDATE message_attachment_cleanup_dispatch SET next_attempt_at = statement_timestamp() WHERE upload_id = ?",
          id);
      useCase.execute(id);
    }
    useCase.execute(id);

    verify(storage).installFence("message-files", key, id, OptionalLong.empty());
    verify(storage).installFence("message-files", key, id, OptionalLong.of(81));
    verify(storage).delete(new ObjectVersion("message-files", key, 81));
    verify(storage, never()).delete(new ObjectVersion("message-files", key, 82));
  }

  private static void existingFence(
      AttachmentCleanupStorage storage, MessageUploadReservation reservation) {
    when(storage.observe("message-files", reservation.objectKey(), reservation.uploadId()))
        .thenReturn(Optional.of(new LiveObject(1000, true)));
  }

  @Test
  void cleanupPreservesAnUnrecognizedLiveVersionOfAConfirmedUpload() throws Exception {
    var storage = mock(AttachmentCleanupStorage.class);
    var useCase = cleanup(storage, mock(AttachmentCleanupSignalPublisher.class));
    var upload = reserve.reserve(ACTOR, UUID.randomUUID(), DM, FILE);
    var id = upload.uploadId();
    var key = upload.objectKey();
    confirm.handle(finalization("message-files", key, 81, Instant.now()));
    makeCleanupDue(id);
    useCase.acceptClosure(id, AttachmentClosureResult.CLOSED);
    when(storage.observe("message-files", key, id))
        .thenReturn(Optional.of(new LiveObject(82, false)));

    useCase.execute(id);

    verify(storage, never()).installFence(any(), any(), any(), any());
    verify(storage, never()).delete(any());
  }

  private static CleanupOperations cleanup(
      AttachmentCleanupStorage storage, AttachmentCleanupSignalPublisher publisher) {
    var transactions = persistence.bean(TransactionManager.class);
    var work = persistence.bean(AttachmentCleanupExecutionRepository.class);
    var reservations = persistence.bean(MessageUploadReservationRepository.class);
    var dispatch = mock(AttachmentCleanupDispatch.class);
    return new CleanupOperations(
        new ExecuteAttachmentCleanupUseCaseImpl(
            transactions, work, reservations, publisher, storage, dispatch, Optional.empty()),
        new AcceptAttachmentClosureUseCaseImpl(
            transactions, work, reservations, dispatch, persistence.bean(ConfigVault.class)));
  }

  private record CleanupOperations(
      ExecuteAttachmentCleanupUseCase execution, AcceptAttachmentClosureUseCase closure) {
    void execute(UUID uploadId) {
      execution.handle(uploadId);
    }

    void acceptClosure(UUID uploadId, AttachmentClosureResult result) {
      closure.handle(uploadId, result);
    }
  }

  @Test
  void linkedDeletionUsesMessagingAuthorityAndReplaysTheResultWithoutAnotherDelete() {
    var transactions = persistence.bean(TransactionManager.class);
    var state = persistence.bean(LinkedAttachmentDeletionRepository.class);
    var work = persistence.bean(AttachmentCleanupExecutionRepository.class);
    var reservations = persistence.bean(MessageUploadReservationRepository.class);
    var dispatch = mock(AttachmentCleanupDispatch.class);
    var publisher = mock(AttachmentCleanupSignalPublisher.class);
    var storage = mock(AttachmentCleanupStorage.class);
    var config = persistence.bean(ConfigVault.class);
    var linked =
        new LinkedAttachmentDeletionUseCase(
            transactions, state, work, reservations, dispatch, publisher, config);
    var execute =
        new ExecuteAttachmentCleanupUseCaseImpl(
            transactions, work, reservations, publisher, storage, dispatch, Optional.of(linked));
    var reservation = reserve.reserve(ACTOR, UUID.randomUUID(), DM, FILE);
    var object = finalization("message-files", reservation.objectKey(), 91, Instant.now());
    when(storage.observe("message-files", reservation.objectKey(), reservation.uploadId()))
        .thenReturn(Optional.of(new LiveObject(91, false)), Optional.of(new LiveObject(92, true)));
    when(storage.installFence(
            "message-files", reservation.objectKey(), reservation.uploadId(), OptionalLong.of(91)))
        .thenReturn(92L);
    confirm.handle(object);
    var request =
        new LinkedAttachmentDeletion(
            UUID.randomUUID(),
            reservation.uploadId(),
            UUID.randomUUID(),
            ACTOR,
            "dm",
            DM.scopeId());
    var wrong =
        new LinkedAttachmentDeletion(
            UUID.randomUUID(),
            reservation.uploadId(),
            UUID.randomUUID(),
            ACTOR,
            "dm",
            UUID.randomUUID());
    linked.admit(wrong);
    verify(publisher)
        .publishLinkedDeletionResult(
            new LinkedAttachmentDeletionRepository.Record(wrong, Optional.of("FAILED")));
    verifyNoInteractions(storage);
    linked.admit(request);
    assertThat(status.handle(reservation.uploadId(), ACTOR)).contains(MessageUploadStatus.CLOSED);
    linked.admit(request);
    verify(dispatch, times(2)).wake(reservation.uploadId());
    verifyNoInteractions(storage);
    execute.handle(reservation.uploadId());
    linked.admit(request);
    execute.handle(reservation.uploadId());
    verify(storage).delete(object.object());
    verify(storage)
        .installFence(
            "message-files", reservation.objectKey(), reservation.uploadId(), OptionalLong.of(91));
    verify(publisher, times(2))
        .publishLinkedDeletionResult(
            new LinkedAttachmentDeletionRepository.Record(request, Optional.of("COMPLETED")));
  }

  @Test
  void cleanupStopsRetryingAfterFiveTechnicalFailures() throws Exception {
    var storage = mock(AttachmentCleanupStorage.class);
    var useCase = cleanup(storage, mock(AttachmentCleanupSignalPublisher.class));
    var reservation = reserve.reserve(ACTOR, UUID.randomUUID(), DM, FILE);
    var id = reservation.uploadId();
    var generation = finalization("message-files", reservation.objectKey(), 66, Instant.now());
    existingFence(storage, reservation);
    confirm.handle(generation);
    makeCleanupDue(id);
    useCase.acceptClosure(id, AttachmentClosureResult.CLOSED);
    doThrow(new IllegalStateException("storage unavailable"))
        .when(storage)
        .delete(generation.object());
    for (int attempt = 0; attempt < 5; attempt++) {
      updateReservation(
          "UPDATE message_attachment_cleanup_dispatch SET next_attempt_at = statement_timestamp() WHERE upload_id = ?",
          id);
      useCase.execute(id);
    }
    useCase.execute(id);
    verify(storage, times(5)).delete(generation.object());
  }

  private static void makeCleanupDue(UUID uploadId) throws Exception {
    updateReservation(
        "UPDATE message_attachment_cleanup_dispatch SET eligible_at = statement_timestamp() - interval '1 second' WHERE upload_id = ?",
        uploadId);
  }

  @Test
  void failedAndUnprocessedConfirmedSignalsAreRecoverableWithTheSameIdentity() throws Exception {
    var attempt = reserve.reserve(ACTOR, UUID.randomUUID(), DM, FILE);
    var tasks = persistence.bean(AttachmentCleanupDispatchRepository.class);
    var transactions = persistence.bean(TransactionManager.class);
    var publisher = persistence.bean(AttachmentCleanupSignalPublisher.class);
    reset(publisher);
    var dispatch = persistence.bean(DispatchAttachmentCleanupUseCase.class);
    var recovery = persistence.bean(RecoverAttachmentCleanupUseCase.class);
    var uploadId = attempt.uploadId();
    doThrow(new IllegalStateException("broker unavailable"))
        .doNothing()
        .when(publisher)
        .publish(eq(uploadId), any(Duration.class));

    dispatch.handle(uploadId);
    assertThat(transactions.transact(() -> tasks.claim(Optional.of(uploadId), 1))).isEmpty();
    updateReservation(
        "UPDATE message_attachment_cleanup_dispatch SET dispatch_lease_until = statement_timestamp() WHERE upload_id = ?",
        uploadId);
    dispatch.handle(uploadId);
    assertThat(transactions.transact(() -> tasks.claim(Optional.of(uploadId), 1))).isEmpty();

    updateReservation(
        "UPDATE message_attachment_cleanup_dispatch SET eligible_at = statement_timestamp(), next_dispatch_at = statement_timestamp() WHERE upload_id = ?",
        uploadId);
    recovery.handle();
    assertThat(transactions.transact(tasks::startRecovery)).isFalse();
    verify(publisher, times(3)).publish(eq(uploadId), any(Duration.class));
    verify(publisher).publish(uploadId, Duration.ZERO);
  }

  @Test
  void reservationAndCleanupIntentCommitTogetherAndReplayKeepsOneDeadline() throws Exception {
    var key = UUID.randomUUID();
    var attempt = reserve.reserve(ACTOR, key, DM, FILE);
    assertThat(reserve.reserve(ACTOR, key, DM, FILE)).isEqualTo(attempt);
    try (var connection =
            DriverManager.getConnection(
                POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
        var select =
            connection.prepareStatement(
                "SELECT eligible_at FROM message_attachment_cleanup_dispatch WHERE upload_id = ?")) {
      select.setObject(1, attempt.uploadId());
      try (var rows = select.executeQuery()) {
        assertThat(rows.next()).isTrue();
        assertThat(rows.getTimestamp(1).toInstant())
            .isEqualTo(attempt.expiresAt().plus(Duration.ofHours(24)));
        assertThat(rows.next()).isFalse();
      }
    }

    var withoutCleanup = UUID.randomUUID();
    var reservations = persistence.bean(MessageUploadReservationRepository.class);
    var transactions = persistence.bean(TransactionManager.class);
    transactions.mutate(
        () ->
            reservations.insertIfAbsent(
                new MessageUploadReservation(
                    withoutCleanup,
                    ACTOR,
                    UUID.randomUUID(),
                    DM,
                    FILE,
                    DM.objectKey(withoutCleanup),
                    Instant.now().plus(Duration.ofMinutes(7))),
                Optional.empty()));
    try (var connection =
            DriverManager.getConnection(
                POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
        var select =
            connection.prepareStatement(
                "SELECT 1 FROM message_attachment_cleanup_dispatch WHERE upload_id = ?")) {
      select.setObject(1, withoutCleanup);
      try (var rows = select.executeQuery()) {
        assertThat(rows.next()).isFalse();
      }
    }

    var rolledBack = UUID.randomUUID();
    assertThatThrownBy(
            () ->
                transactions.mutate(
                    () -> {
                      reserve.reserve(ACTOR, rolledBack, DM, FILE);
                      throw new IllegalStateException("force rollback");
                    }))
        .isInstanceOf(IllegalStateException.class);
    assertThat(transactions.transact(() -> reservations.find(ACTOR, rolledBack))).isEmpty();
  }

  @Test
  void channelDownloadsRequireCurrentPermissionLinkAndFinalization() {
    var target = new MessageUploadDestination(Optional.of(UUID.randomUUID()), UUID.randomUUID());
    var reservation = reserve.reserve(ACTOR, UUID.randomUUID(), target, FILE);
    var uploadId = reservation.uploadId();
    var authorities = mock(MessageAttachmentAuthorities.class);
    var signer = mock(MessageAttachmentDownloadSigner.class);
    var download = downloadUseCase(authorities, signer);
    assertDownloadRejected(download, uploadId, Reason.FORBIDDEN);
    when(authorities.canRead("mateo", target.serverId().orElseThrow(), target.scopeId()))
        .thenReturn(true);
    assertDownloadRejected(download, uploadId, Reason.NOT_FOUND);
    when(authorities.linked(uploadId, target.scopeId())).thenReturn(true);
    assertDownloadRejected(download, uploadId, Reason.UPLOAD_PENDING);
    verifyNoInteractions(signer);

    var event = finalization("message-files", reservation.objectKey(), 42, Instant.now());
    confirm.handle(event);
    var signed = URI.create("https://storage.example.invalid/object");
    // Simulate a Messaging delete committing after authorization, while the URL is being signed.
    when(signer.sign(event.object(), FILE))
        .thenAnswer(
            ignored -> {
              when(authorities.linked(uploadId, target.scopeId())).thenReturn(false);
              return signed;
            });
    assertThat(download.handle(uploadId, "mateo")).isEqualTo(signed);
    assertDownloadRejected(download, uploadId, Reason.NOT_FOUND);
    verify(signer).sign(event.object(), FILE);
    assertThat(status.handle(uploadId, ACTOR)).contains(MessageUploadStatus.CONFIRMED);
  }

  @Test
  void directDownloadsAskMessagingAgainAndDenyImmediatelyAfterDeletion() {
    var reservation = reserve.reserve(ACTOR, UUID.randomUUID(), DM, FILE);
    var uploadId = reservation.uploadId();
    var authorities = mock(MessageAttachmentAuthorities.class);
    var signer = mock(MessageAttachmentDownloadSigner.class);
    var download = downloadUseCase(authorities, signer);
    when(authorities.canReadDirectAttachment("mateo", DM.scopeId(), uploadId)).thenReturn(true);
    assertDownloadRejected(download, uploadId, Reason.UPLOAD_PENDING);
    verifyNoInteractions(signer);

    var event = finalization("message-files", reservation.objectKey(), 71, Instant.now());
    confirm.handle(event);
    var signed = URI.create("https://storage.example.invalid/object");
    when(signer.sign(event.object(), FILE)).thenReturn(signed);
    assertThat(download.handle(uploadId, "mateo")).isEqualTo(signed);

    when(authorities.canReadDirectAttachment("mateo", DM.scopeId(), uploadId)).thenReturn(false);
    assertDownloadRejected(download, uploadId, Reason.NOT_FOUND);
    when(authorities.canReadDirectAttachment("mateo", DM.scopeId(), uploadId))
        .thenThrow(new AttachmentDownloadRejected(Reason.DOWNLOAD_UNAVAILABLE));
    assertDownloadRejected(download, uploadId, Reason.DOWNLOAD_UNAVAILABLE);
    verify(authorities, times(4)).canReadDirectAttachment("mateo", DM.scopeId(), uploadId);
    verify(signer).sign(event.object(), FILE);
  }

  private static DownloadMessageAttachmentUseCase downloadUseCase(
      MessageAttachmentAuthorities authorities, MessageAttachmentDownloadSigner signer) {
    return new DownloadMessageAttachmentUseCase(
        persistence.bean(TransactionManager.class),
        persistence.bean(MessageUploadReservationRepository.class),
        authorities,
        signer);
  }

  private static void assertDownloadRejected(
      DownloadMessageAttachmentUseCase download, UUID uploadId, Reason expected) {
    assertThatThrownBy(() -> download.handle(uploadId, "mateo"))
        .isInstanceOfSatisfying(
            AttachmentDownloadRejected.class,
            error -> assertThat(error.getReason()).isEqualTo(expected));
  }

  @BeforeAll
  static void start() {
    POSTGRES.start();
    var source =
        new DriverManagerDataSource(
            POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
    Flyway.configure().dataSource(source).load().migrate();
    persistence = new JpaPersistenceFixture(source, false, false, false, false, true);
    reserve = persistence.bean(ReserveMessageUploadUseCase.class);
    confirm = persistence.bean(ConfirmMessageUploadUseCase.class);
    status =
        new ReadMessageUploadStatusUseCase(
            persistence.bean(MessageUploadReservationRepository.class),
            persistence.bean(TransactionManager.class));
  }

  @AfterAll
  static void stop() {
    try {
      if (persistence != null) persistence.close();
    } finally {
      POSTGRES.stop();
    }
  }

  @Test
  void aSigningFailurePreservesTheReservationForAReplay() {
    var key = UUID.randomUUID();
    var unsuccessful =
        new PrepareMessageUploadUseCase(
            reserve,
            attempt -> {
              throw new MessageUploadSigningFailure(
                  new IllegalStateException("simulated signer failure"));
            },
            Optional.empty());
    assertThatThrownBy(() -> unsuccessful.prepare(ACTOR, key, DM, FILE))
        .isInstanceOf(MessageUploadSigningFailure.class);
    var original = reserve.reserve(ACTOR, key, DM, FILE);
    var successful =
        new PrepareMessageUploadUseCase(
            reserve,
            attempt ->
                new MessageUploadGrant(
                    attempt.uploadId(),
                    URI.create("https://example.invalid"),
                    Map.of(),
                    attempt.expiresAt()),
            Optional.empty());
    var grant = successful.prepare(ACTOR, key, DM, FILE);
    assertThat(grant.uploadId()).isEqualTo(original.uploadId());
    assertThat(grant.expiresAt()).isEqualTo(original.expiresAt());
  }

  @Test
  void concurrentRetriesShareOneReservationAndPreserveItsDeadline() throws Exception {
    UUID key = UUID.randomUUID();
    var start = new CyclicBarrier(2);
    try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
      var first =
          executor.submit(
              () -> {
                start.await(5, TimeUnit.SECONDS);
                return reserve.reserve(ACTOR, key, DM, FILE);
              });
      var second =
          executor.submit(
              () -> {
                start.await(5, TimeUnit.SECONDS);
                return reserve.reserve(ACTOR, key, DM, FILE);
              });
      var committed = first.get(15, TimeUnit.SECONDS);
      assertThat(second.get(15, TimeUnit.SECONDS)).isEqualTo(committed);
      assertThat(reserve.reserve(ACTOR, key, DM, FILE)).isEqualTo(committed);
      assertThat(committed.objectKey()).isEqualTo("dm-files/" + committed.uploadId());
      assertThat(committed.expiresAt())
          .isBetween(
              Instant.now().plus(Duration.ofMinutes(6)), Instant.now().plus(Duration.ofMinutes(8)));
    }
  }

  @Test
  void changingDetailsConflictsAndActorsAreIsolated() {
    UUID key = UUID.randomUUID();
    UUID server = UUID.randomUUID();
    var channel = new MessageUploadDestination(Optional.of(server), UUID.randomUUID());
    var initial = reserve.reserve(ACTOR, key, channel, FILE);
    assertThat(initial.objectKey()).isEqualTo("server-files/" + server + "/" + initial.uploadId());
    assertThatThrownBy(() -> reserve.reserve(ACTOR, key, DM, FILE))
        .isInstanceOf(MessageConflict.class);
    assertThatThrownBy(() -> reserve.reserve(ACTOR, key, channel, "otro.pdf"))
        .isInstanceOf(MessageConflict.class);
    assertThat(reserve.reserve("mateo", key, channel, FILE).uploadId())
        .isNotEqualTo(initial.uploadId());
  }

  @Test
  void expiredAttemptRequiresANewKeyAndGetsADifferentObject() throws Exception {
    UUID key = UUID.randomUUID();
    var initial = reserve.reserve(ACTOR, key, DM, FILE);
    try (var connection =
            DriverManager.getConnection(
                POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
        var expire =
            connection.prepareStatement(
                "UPDATE message_upload_reservation SET expires_at = statement_timestamp() WHERE upload_id = ?")) {
      expire.setObject(1, initial.uploadId());
      assertThat(expire.executeUpdate()).isEqualTo(1);
    }
    assertThatThrownBy(() -> reserve.reserve(ACTOR, key, DM, FILE))
        .isInstanceOf(ExpiredMessageUploadReservation.class);
    assertThat(reserve.reserve(ACTOR, UUID.randomUUID(), DM, FILE).objectKey())
        .isNotEqualTo(initial.objectKey());
  }

  @Test
  void confirmsLateNotificationsAndRejectsForeignObjectsAndConflictingGenerations()
      throws Exception {
    var reservation = reserve.reserve(ACTOR, UUID.randomUUID(), DM, FILE);
    var createdAt = reservation.expiresAt().minus(Duration.ofMinutes(6));
    updateReservation(
        "UPDATE message_upload_reservation SET expires_at = statement_timestamp() - interval '1 second' WHERE upload_id = ?",
        reservation.uploadId());
    var original = finalization("message-files", reservation.objectKey(), 42, createdAt);
    assertThat(status.handle(reservation.uploadId(), ACTOR)).contains(MessageUploadStatus.PENDING);
    assertThat(status.handle(reservation.uploadId(), "other")).isEmpty();
    assertThat(confirm.handle(finalization("other-bucket", reservation.objectKey(), 42, createdAt)))
        .isEqualTo(MessageUploadConfirmationResult.UNRESERVED);
    assertThat(
            confirm.handle(
                finalization("message-files", "dm-files/" + UUID.randomUUID(), 42, createdAt)))
        .isEqualTo(MessageUploadConfirmationResult.UNRESERVED);
    assertThat(confirm.handle(original)).isEqualTo(MessageUploadConfirmationResult.CONFIRMED);
    assertThat(status.handle(reservation.uploadId(), ACTOR))
        .contains(MessageUploadStatus.CONFIRMED);
    assertThat(confirm.handle(original)).isEqualTo(MessageUploadConfirmationResult.DUPLICATE);
    assertThat(
            confirm.handle(finalization("message-files", reservation.objectKey(), 43, createdAt)))
        .isEqualTo(MessageUploadConfirmationResult.CONFLICT);
    assertThat(confirm.handle(original)).isEqualTo(MessageUploadConfirmationResult.DUPLICATE);

    var closed = reserve.reserve(ACTOR, UUID.randomUUID(), DM, FILE);
    updateReservation(
        "UPDATE message_upload_reservation SET closed = TRUE WHERE upload_id = ?",
        closed.uploadId());
    assertThat(confirm.handle(finalization("message-files", closed.objectKey(), 42, createdAt)))
        .isEqualTo(MessageUploadConfirmationResult.CLOSED);
    assertThat(status.handle(closed.uploadId(), ACTOR)).contains(MessageUploadStatus.CLOSED);
  }

  @Test
  void concurrentNotificationsConfirmOneGeneration() throws Exception {
    var reservation = reserve.reserve(ACTOR, UUID.randomUUID(), DM, FILE);
    var event = finalization("message-files", reservation.objectKey(), 42, Instant.now());
    var start = new CyclicBarrier(2);
    try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
      var first =
          executor.submit(
              () -> {
                start.await(5, TimeUnit.SECONDS);
                return confirm.handle(event);
              });
      var second =
          executor.submit(
              () -> {
                start.await(5, TimeUnit.SECONDS);
                return confirm.handle(event);
              });
      assertThat(List.of(first.get(15, TimeUnit.SECONDS), second.get(15, TimeUnit.SECONDS)))
          .containsExactlyInAnyOrder(
              MessageUploadConfirmationResult.CONFIRMED, MessageUploadConfirmationResult.DUPLICATE);
    }
  }

  private static MessageUploadFinalization finalization(
      String bucket, String object, long generation, Instant createdAt) {
    return new MessageUploadFinalization(
        new ObjectVersion(bucket, object, generation), 25, createdAt);
  }

  @Test
  void aFailureBeforeCommitLeavesConfirmationAvailableForRedelivery() {
    var reservation = reserve.reserve(ACTOR, UUID.randomUUID(), DM, FILE);
    var event = finalization("message-files", reservation.objectKey(), 42, Instant.now());
    var transactions = persistence.bean(TransactionManager.class);

    assertThatThrownBy(
            () ->
                transactions.mutate(
                    () -> {
                      assertThat(confirm.handle(event))
                          .isEqualTo(MessageUploadConfirmationResult.CONFIRMED);
                      TransactionSynchronizationManager.registerSynchronization(
                          new TransactionSynchronization() {
                            @Override
                            public void beforeCommit(boolean readOnly) {
                              throw new IllegalStateException("simulated failure before commit");
                            }
                          });
                    }))
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("simulated failure before commit");
    assertThat(confirm.handle(event)).isEqualTo(MessageUploadConfirmationResult.CONFIRMED);
  }

  private static void updateReservation(String sql, UUID uploadId) throws Exception {
    try (var connection =
            DriverManager.getConnection(
                POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
        var update = connection.prepareStatement(sql)) {
      update.setObject(1, uploadId);
      assertThat(update.executeUpdate()).isEqualTo(1);
    }
  }
}
