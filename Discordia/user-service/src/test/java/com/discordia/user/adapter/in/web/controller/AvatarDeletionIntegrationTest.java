package com.discordia.user.adapter.in.web.controller;

import static org.assertj.core.api.Assertions.*;

import com.discordia.user.adapter.in.messaging.AvatarDeletionCompletedListener;
import com.discordia.user.adapter.out.persistence.outbox.*;
import com.discordia.user.adapter.out.persistence.repository.avatar.AvatarOutboxRepository;
import com.discordia.user.application.command.confirmavatardeletion.*;
import com.discordia.user.application.command.retryavatardeletion.*;
import com.discordia.user.application.port.out.AvatarDeletionDispatchPort;
import com.discordia.user.domain.model.*;
import com.discordia.user.domain.port.out.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

class AvatarDeletionIntegrationTest extends AvatarIntegrationSupport {
  @Autowired private AvatarDeletionRepositoryPort deletions;
  @Autowired private AvatarDeletionInboxPort receipts;
  @Autowired private AvatarDeletionDispatchPort dispatch;
  @Autowired private RetryAvatarDeletionCommandHandler retry;
  @Autowired private ConfirmAvatarDeletionCommandHandler confirm;
  @Autowired private AvatarDeletionCompletedListener listener;
  @Autowired private AvatarOutboxRepository outbox;
  @Autowired private PlatformTransactionManager transactions;
  @Autowired private ObjectMapper json;

  @BeforeEach
  @AfterEach
  void clearOutbox() {
    outbox.deleteAll();
  }

  private AvatarDeletion seed(boolean published) {
    var now = Instant.now().truncatedTo(java.time.temporal.ChronoUnit.MICROS);
    var deletion =
        new AvatarDeletion(
            UUID.randomUUID(),
            UUID.randomUUID(),
            "INVALID_IMAGE",
            now.minus(Duration.ofDays(3)),
            1,
            UUID.randomUUID(),
            now.minusSeconds(10),
            null);
    new TransactionTemplate(transactions)
        .executeWithoutResult(
            status -> {
              deletions.save(deletion);
              dispatch.enqueue(deletion);
            });
    if (published) {
      var event = outbox.findById(deletion.eventId()).orElseThrow();
      event.setPublishedAt(now.minus(Duration.ofDays(2)));
      outbox.save(event);
    }
    return deletion;
  }

  private ConfirmAvatarDeletionCommand confirmation(AvatarDeletion deletion, UUID event) {
    return new ConfirmAvatarDeletionCommand(
        event, deletion.deletionId(), deletion.uploadId(), 1, Instant.now().minusSeconds(60));
  }

  @Test
  void concurrentSchedulersCreateExactlyOneNewCycleAndOneOutboxMessage() throws Exception {
    var first = seed(true);
    try (var executor = Executors.newFixedThreadPool(2)) {
      var barrier = new CyclicBarrier(2);
      var tasks =
          List.<Callable<Void>>of(
              () -> {
                barrier.await();
                retry.handle(new RetryAvatarDeletionCommand(first.deletionId()));
                return null;
              },
              () -> {
                barrier.await();
                retry.handle(new RetryAvatarDeletionCommand(first.deletionId()));
                return null;
              });
      for (var task : executor.invokeAll(tasks)) task.get(15, TimeUnit.SECONDS);
    }
    var current = deletions.findById(first.deletionId()).orElseThrow();
    assertThat(current.requestNumber()).isEqualTo(2);
    assertThat(current.eventId()).isNotEqualTo(first.eventId());
    assertThat(outbox.count()).isEqualTo(2);
    var body = json.readTree(outbox.findById(current.eventId()).orElseThrow().getPayload());
    assertThat(body.get("deletion_id").asString()).isEqualTo(first.deletionId().toString());
    assertThat(body.get("request_no").asLong()).isEqualTo(2);
    assertThat(body.has("objects")).isFalse();
    assertThat(body.get("not_before").asString()).isEqualTo(first.notBefore().toString());
  }

  @Test
  void unpublishedCommandsAreRetriedByOutboxWithoutCreatingNewCycles() {
    var deletion = seed(false);
    retry.handle(new RetryAvatarDeletionCommand(deletion.deletionId()));
    assertThat(outbox.count()).isEqualTo(1);
    assertThat(deletions.findById(deletion.deletionId()).orElseThrow().requestNumber())
        .isEqualTo(1);
  }

  @Test
  void brokerPublicationDoesNotMeanDeletionCompletedAndLatePublicationDelaysRetry() {
    var deletion = seed(true);
    var event = outbox.findById(deletion.eventId()).orElseThrow();
    event.setPublishedAt(Instant.now().truncatedTo(java.time.temporal.ChronoUnit.MICROS));
    outbox.save(event);
    retry.handle(new RetryAvatarDeletionCommand(deletion.deletionId()));
    var current = deletions.findById(deletion.deletionId()).orElseThrow();
    assertThat(current.completedAt()).isNull();
    assertThat(current.retryAfter()).isEqualTo(event.getPublishedAt().plus(Duration.ofHours(24)));
    assertThat(outbox.count()).isEqualTo(1);
  }

  @Test
  void lateAndDuplicateConfirmationsCompleteWithoutTouchingOtherDeletions() throws Exception {
    var first = seed(true);
    var other = seed(true);
    retry.handle(new RetryAvatarDeletionCommand(first.deletionId()));
    var result = confirmation(first, UUID.randomUUID());
    try (var executor = Executors.newFixedThreadPool(2)) {
      var tasks =
          List.<Callable<Void>>of(
              () -> {
                confirm.handle(result);
                return null;
              },
              () -> {
                confirm.handle(result);
                return null;
              });
      for (var task : executor.invokeAll(tasks)) task.get(15, TimeUnit.SECONDS);
    }
    assertThat(avatarDeletionInbox.count()).isEqualTo(1);
    assertThat(deletions.findById(first.deletionId()).orElseThrow().completedAt()).isNotNull();
    assertThat(deletions.findById(other.deletionId()).orElseThrow().completedAt()).isNull();
    retry.handle(new RetryAvatarDeletionCommand(first.deletionId()));
    assertThat(outbox.count()).isEqualTo(3);
  }

  @Test
  void wrongUploadConfirmationLeavesTheDeletionPendingAndDoesNotRecordInbox() {
    var deletion = seed(true);
    assertThatThrownBy(
            () ->
                confirm.handle(
                    new ConfirmAvatarDeletionCommand(
                        UUID.randomUUID(),
                        deletion.deletionId(),
                        UUID.randomUUID(),
                        1,
                        Instant.now().minusSeconds(60))))
        .isInstanceOf(com.discordia.user.domain.exception.InvalidAvatarValidationException.class);
    assertThat(deletions.findById(deletion.deletionId()).orElseThrow().completedAt()).isNull();
    assertThat(avatarDeletionInbox.count()).isZero();
  }

  @Test
  void unknownOlderRequestNumberCannotCompleteAMigratedObligation() {
    var first = seed(true);
    var withGap =
        new AvatarDeletion(
            first.deletionId(),
            first.uploadId(),
            first.reason(),
            first.notBefore(),
            8,
            UUID.randomUUID(),
            first.retryAfter(),
            null);
    new TransactionTemplate(transactions)
        .executeWithoutResult(
            status -> {
              deletions.save(withGap);
              dispatch.enqueue(withGap);
            });
    assertThat(dispatch.wasRequested(first.deletionId(), 1)).isTrue();
    assertThat(dispatch.wasRequested(first.deletionId(), 8)).isTrue();
    assertThat(dispatch.wasRequested(first.deletionId(), 4)).isFalse();
    assertThatThrownBy(
            () ->
                confirm.handle(
                    new ConfirmAvatarDeletionCommand(
                        UUID.randomUUID(),
                        first.deletionId(),
                        first.uploadId(),
                        4,
                        Instant.now().minusSeconds(60))))
        .isInstanceOf(com.discordia.user.domain.exception.InvalidAvatarValidationException.class);
    assertThat(deletions.findById(first.deletionId()).orElseThrow().completedAt()).isNull();
    assertThat(avatarDeletionInbox.count()).isZero();
  }

  @Test
  void inboxInsertFailureRollsBackCompletion() {
    var first = seed(true);
    var other = seed(true);
    UUID event = UUID.randomUUID();
    new TransactionTemplate(transactions)
        .executeWithoutResult(
            status -> receipts.recordProcessed(event, other.deletionId(), Instant.now()));
    // Simulate another consumer inserting the receipt after the first lookup.
    var racingInbox =
        new AvatarDeletionInboxPort() {
          public Optional<UUID> findProcessedDeletion(UUID id) {
            return Optional.empty();
          }

          public void recordProcessed(UUID id, UUID deletion, Instant processedAt) {
            receipts.recordProcessed(id, deletion, processedAt);
          }
        };
    var handler =
        new ConfirmAvatarDeletionCommandHandlerImpl(
            deletions, racingInbox, Clock.systemUTC(), dispatch);
    assertThatThrownBy(
            () ->
                new TransactionTemplate(transactions)
                    .executeWithoutResult(status -> handler.handle(confirmation(first, event))))
        .isInstanceOf(RuntimeException.class);
    assertThat(deletions.findById(first.deletionId()).orElseThrow().completedAt()).isNull();
    assertThat(receipts.findProcessedDeletion(event)).contains(other.deletionId());
  }

  @Test
  void consumesTheCompletedEventWithExactReferencesAndRejectsMalformedMessages() {
    var deletion = seed(true);
    var payload =
        Map.of(
            "event_id",
            UUID.randomUUID(),
            "event_type",
            "AvatarObjectsDeletionCompleted.v2",
            "deletion_id",
            deletion.deletionId(),
            "upload_id",
            deletion.uploadId(),
            "request_no",
            1,
            "outcome",
            "COMPLETED",
            "completed_at",
            Instant.now().minusSeconds(60).toString());
    listener.onCompleted(new Message(json.writeValueAsBytes(payload), new MessageProperties()));
    assertThat(deletions.findById(deletion.deletionId()).orElseThrow().completedAt()).isNotNull();
    assertThatThrownBy(
            () -> listener.onCompleted(new Message("{}".getBytes(), new MessageProperties())))
        .isInstanceOf(AmqpRejectAndDontRequeueException.class);
  }
}
