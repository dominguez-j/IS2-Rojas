package com.discordia.bis.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

import com.discordia.bis.adapter.shared.JsonUtilities;
import com.discordia.bis.application.command.outbox.claimPublicationTasks.ClaimPublicationTasksHandlerImpl;
import com.discordia.bis.application.command.outbox.confirmPublication.ConfirmPublicationHandlerImpl;
import com.discordia.bis.application.command.outbox.recordPublicationFailure.RecordPublicationFailureHandlerImpl;
import com.discordia.bis.application.model.factory.pendingEvent.PendingEventFactoryImpl;
import com.discordia.bis.application.model.valueObject.*;
import com.discordia.bis.application.port.out.*;
import com.discordia.bis.application.query.outbox.findPendingEvent.FindPendingEventHandlerImpl;
import com.discordia.bis.application.usecase.outbox.claimPublicationTasks.ClaimPublicationTasksUseCaseImpl;
import com.discordia.bis.application.usecase.outbox.confirmPublication.ConfirmPublicationUseCaseImpl;
import com.discordia.bis.application.usecase.outbox.publishPendingEvent.PublishPendingEventUseCaseImpl;
import com.discordia.bis.support.DirectTransactions;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class OutboxPublicationApplicationServiceTest {
  private final OutboxRepository repository = mock(OutboxRepository.class);
  private final TaskRepository tasks = mock(TaskRepository.class);
  private final EventPublisher publisher = mock(EventPublisher.class);
  private final WorkflowLog log = mock(WorkflowLog.class);
  private final TransactionManager transactions = new DirectTransactions();
  private final PayloadService payloads = new JsonUtilities(JsonMapper.builder().build());
  private final UUID eventId = UUID.randomUUID();
  private final String taskPayload = payloads.buildPayloadFromUuid("event_id", eventId);
  private final TaskClaim claim =
      new TaskClaim(
          UUID.randomUUID(),
          TaskKind.PUBLISH_OUTBOX,
          taskPayload,
          UUID.randomUUID(),
          Instant.now().plusSeconds(120));
  private final WorkerTask task = mock(WorkerTask.class);
  private final OutboxEntry entry =
      OutboxEntry.builder()
          .eventId(eventId)
          .resultKey("validation:test")
          .eventType("AvatarValidationCompleted.v1")
          .exchangeName("avatar.events")
          .routingKey("avatar.validated.v1")
          .payload("{}")
          .state(OutboxState.PENDING)
          .createdAt(Instant.now())
          .build();
  private final PendingEvent event =
      new PendingEvent(
          eventId, entry.eventType(), entry.exchangeName(), entry.routingKey(), entry.payload());
  private final OutboxPublicationApplicationServiceImpl service =
      new OutboxPublicationApplicationServiceImpl(
          new ClaimPublicationTasksUseCaseImpl(new ClaimPublicationTasksHandlerImpl(tasks)),
          new PublishPendingEventUseCaseImpl(
              new FindPendingEventHandlerImpl(
                  tasks, repository, new PendingEventFactoryImpl(), payloads),
              publisher,
              new ConfirmPublicationUseCaseImpl(
                  new ConfirmPublicationHandlerImpl(tasks, repository, transactions, payloads),
                  log,
                  transactions),
              new RecordPublicationFailureHandlerImpl(tasks, transactions),
              log),
          Optional.empty());

  private void givenOwnedPendingEvent() {
    when(task.kind()).thenReturn(TaskKind.PUBLISH_OUTBOX);
    when(task.payload()).thenReturn(taskPayload);
    when(tasks.getByIdAndTokenIfOwned(claim.taskId(), claim.token())).thenReturn(Optional.of(task));
    when(tasks.getById(claim.taskId())).thenReturn(Optional.of(task));
    when(repository.findById(eventId)).thenReturn(Optional.of(entry));
  }

  @Test
  void recordsSentOnlyAfterThePublisherReturnsSuccessfully() {
    givenOwnedPendingEvent();
    when(tasks.markTaskCompleted(claim.taskId(), claim.token())).thenReturn(true);
    when(repository.markEntrySent(entry)).thenReturn(true);
    assertThat(service.publish(claim).confirmed()).isTrue();
    var order = inOrder(publisher, tasks, repository, log);
    order.verify(tasks).getByIdAndTokenIfOwned(claim.taskId(), claim.token());
    order.verify(repository).findById(eventId);
    order.verify(publisher).publish(event);
    order.verify(tasks).markTaskCompleted(claim.taskId(), claim.token());
    order.verify(tasks).getById(claim.taskId());
    order.verify(repository).findById(eventId);
    order.verify(repository).markEntrySent(entry);
    order.verify(log).publicationConfirmed(event, claim);
  }

  @Test
  void brokerFailureRecordsRetryWithoutMarkingSent() {
    givenOwnedPendingEvent();
    var failure = new IllegalStateException("safe-broker-failure");
    doThrow(failure).when(publisher).publish(event);
    when(tasks.recordFailure(claim.taskId(), claim.token())).thenReturn(true);
    when(task.technicalFailures()).thenReturn(1);
    when(task.lastFailureAt()).thenReturn(Instant.EPOCH);
    when(task.nextAttemptAt()).thenReturn(Instant.EPOCH.plusSeconds(10));
    var result = service.publish(claim);
    assertThat(result.confirmed()).isFalse();
    assertThat(result.retryDelay()).contains(Duration.ofSeconds(10));
    verify(tasks, never()).markTaskCompleted(any(), any());
    verify(repository, never()).markEntrySent(any());
    verify(log).publicationFailed(claim, failure, false);
  }

  @Test
  void fifthFailureAlertsAndLeavesTheEventPendingForRecovery() {
    givenOwnedPendingEvent();
    var failure = new IllegalStateException("safe-broker-failure");
    doThrow(failure).when(publisher).publish(event);
    when(tasks.recordFailure(claim.taskId(), claim.token())).thenReturn(true);
    when(task.technicalFailures()).thenReturn(5);
    var result = service.publish(claim);
    assertThat(result.confirmed()).isFalse();
    assertThat(result.retryDelay()).isEmpty();
    verify(log).publicationFailed(claim, failure, true);
    verify(repository, never()).markEntrySent(any());
  }

  @Test
  void staleReservationDoesNotPublishOrLogSuccess() {
    when(tasks.getByIdAndTokenIfOwned(claim.taskId(), claim.token())).thenReturn(Optional.empty());
    assertThat(service.publish(claim).confirmed()).isFalse();
    verifyNoInteractions(publisher, repository, log);
    verify(tasks).markTaskCompleted(claim.taskId(), claim.token());
  }

  @Test
  void losingTheLeaseAfterPublishingDoesNotConfirmTheEvent() {
    givenOwnedPendingEvent();
    when(tasks.markTaskCompleted(claim.taskId(), claim.token())).thenReturn(false);
    assertThat(service.publish(claim).confirmed()).isFalse();
    verify(publisher).publish(event);
    verify(repository, never()).markEntrySent(any());
    verify(tasks, never()).recordFailure(any(), any());
    verifyNoInteractions(log);
  }

  @Test
  void staleFailureCannotExhaustAnEventOrConsumeAnotherAttempt() {
    givenOwnedPendingEvent();
    doThrow(new IllegalStateException("safe-broker-failure")).when(publisher).publish(event);
    when(tasks.recordFailure(claim.taskId(), claim.token())).thenReturn(false);
    assertThat(service.publish(claim).confirmed()).isFalse();
    verify(tasks).recordFailure(claim.taskId(), claim.token());
    verifyNoInteractions(log);
  }
}
