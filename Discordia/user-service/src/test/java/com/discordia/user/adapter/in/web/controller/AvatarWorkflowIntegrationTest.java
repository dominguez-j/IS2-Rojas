package com.discordia.user.adapter.in.web.controller;

import static com.discordia.user.AvatarTestFixtures.approved;
import static com.discordia.user.AvatarTestFixtures.rejected;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.discordia.user.adapter.in.messaging.AvatarValidationListener;
import com.discordia.user.adapter.out.persistence.UserRepository;
import com.discordia.user.adapter.out.persistence.entity.avatar.AvatarUploadEntity;
import com.discordia.user.adapter.out.persistence.repository.avatar.AvatarOutboxRepository;
import com.discordia.user.adapter.out.persistence.repository.avatar.AvatarUploadRepository;
import com.discordia.user.adapter.out.persistence.repository.avatar.AvatarValidationInboxRepository;
import com.discordia.user.adapter.out.persistence.repository.profile.UserProfileRepository;
import com.discordia.user.application.command.expireavatarupload.*;
import com.discordia.user.application.command.processavatarvalidation.*;
import com.discordia.user.application.command.requestavatarupload.*;
import com.discordia.user.application.port.out.*;
import com.discordia.user.application.result.SignedUploadUrl;
import com.discordia.user.application.service.UserApplicationService;
import com.discordia.user.domain.model.*;
import com.discordia.user.domain.model.valueObject.AvatarUploadStatus;
import com.discordia.user.domain.model.valueObject.Username;
import com.discordia.user.domain.port.out.AvatarUploadRepositoryPort;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.ObjectMapper;

class AvatarWorkflowIntegrationTest extends AvatarIntegrationSupport {
  @Autowired private UserRepository users;
  @Autowired private UserProfileRepository profiles;
  @Autowired private UserApplicationService userService;
  @Autowired private AvatarUploadRepository uploads;
  @Autowired private AvatarValidationInboxRepository inbox;
  @Autowired private AvatarOutboxRepository outbox;
  @Autowired private AvatarUploadRepositoryPort uploadPort;
  @Autowired private RequestAvatarUploadCommandHandler request;
  @Autowired private ProcessAvatarValidationCommandHandler results;
  @Autowired private ExpireAvatarUploadCommandHandler expire;
  @Autowired private AvatarValidationListener listener;
  @Autowired private ObjectMapper json;

  @Autowired
  private org.springframework.amqp.rabbit.listener.RabbitListenerEndpointRegistry listenerRegistry;

  @BeforeEach
  void setUp() {
    clearData();
    profiles.deleteAll();
    users.deleteAll();
    userService.createUser("avatar-workflow@example.com", "testuser", "Password123");
    when(signedUrls.createAvatarUploadUrl(any(), any()))
        .thenAnswer(
            invocation -> {
              UUID id = UUID.randomUUID();
              return new SignedUploadUrl(
                  id,
                  "https://storage.googleapis.com/pending/" + id,
                  Instant.now().plusSeconds(300),
                  Map.of(),
                  "discordia-test-pending",
                  "pending/" + id);
            });
  }

  @AfterEach
  void clearData() {
    inbox.deleteAll();
    uploads.deleteAll();
    outbox.deleteAll();
  }

  @Test
  void allowsConcurrentUnconfirmedAttemptsWithStableUniqueOrder() throws Exception {
    try (var executor = Executors.newFixedThreadPool(4)) {
      var tasks = new ArrayList<Callable<SignedUploadUrl>>();
      for (int i = 0; i < 12; i++) tasks.add(this::requestUpload);
      for (var future : executor.invokeAll(tasks))
        assertThat(future.get(20, TimeUnit.SECONDS)).isNotNull();
    }
    assertThat(uploads.findAll())
        .hasSize(12)
        .extracting(AvatarUploadEntity::getRequestSequence)
        .containsExactlyInAnyOrder(1L, 2L, 3L, 4L, 5L, 6L, 7L, 8L, 9L, 10L, 11L, 12L);
    assertThat(uploads.findAll())
        .extracting(AvatarUploadEntity::getStatus)
        .containsOnly("UNCONFIRMED");
  }

  @Test
  void newAbandonedAttemptDoesNotDisplaceOlderApprovedAvatar() {
    var older = attempt();
    var abandoned = attempt();
    approve(older);
    assertThat(current().uploadId()).isEqualTo(older.uploadId());
    assertThat(uploadPort.findById(abandoned.uploadId()).orElseThrow().status())
        .isEqualTo(AvatarUploadStatus.UNCONFIRMED);
  }

  @Test
  void newestApprovedRequestWinsEvenWhenResultsArriveOutOfOrder() {
    var older = attempt();
    var newer = attempt();
    approve(newer);
    approve(older);
    assertThat(current().uploadId()).isEqualTo(newer.uploadId());
    assertThat(uploadPort.findById(older.uploadId()).orElseThrow().statusReason())
        .isEqualTo("SUPERSEDED");
    assertThat(outbox.findAll()).hasSize(1);
    assertThat(outbox.findAll().getFirst().getExchangeName()).isEqualTo("avatar.commands");
  }

  @Test
  void concurrentValidationCannotLeaveTwoCurrentAvatars() throws Exception {
    var older = attempt();
    var newer = attempt();
    var start = new CountDownLatch(1);
    try (var executor = Executors.newFixedThreadPool(2)) {
      var first =
          executor.submit(
              () -> {
                start.await();
                approve(older);
                return null;
              });
      var second =
          executor.submit(
              () -> {
                start.await();
                approve(newer);
                return null;
              });
      start.countDown();
      first.get(20, TimeUnit.SECONDS);
      second.get(20, TimeUnit.SECONDS);
    }
    assertThat(current().uploadId()).isEqualTo(newer.uploadId());
    assertThat(uploads.findAll().stream().filter(a -> a.getStatus().equals("VALID"))).hasSize(1);
  }

  @Test
  void replacingCurrentExpiresItAndQueuesGenerationSpecificCleanup() {
    var older = attempt();
    approve(older);
    var newer = attempt();
    approve(newer);
    assertThat(current().uploadId()).isEqualTo(newer.uploadId());
    var event = outbox.findAll().getFirst();
    var body = json.readTree(event.getPayload());
    assertThat(body.has("objects")).isFalse();
    assertThat(body.get("upload_id").asString()).isEqualTo(older.uploadId().toString());
  }

  @Test
  void rejectedNewerAttemptKeepsPreviousAvatarAndRequestsDeletion() {
    var older = attempt();
    approve(older);
    var newer = attempt();
    results.handle(
        new ProcessAvatarValidationCommand(UUID.randomUUID(), newer.uploadId(), rejected(newer)));
    assertThat(current().uploadId()).isEqualTo(older.uploadId());
    assertThat(uploadPort.findById(newer.uploadId()).orElseThrow().status())
        .isEqualTo(AvatarUploadStatus.REJECTED);
    assertThat(json.readTree(outbox.findAll().getFirst().getPayload()).has("objects")).isFalse();
  }

  @Test
  void duplicateEventsAndRepeatedResultDoNotRepublishCleanup() {
    var older = attempt();
    var newer = attempt();
    approve(newer);
    UUID eventId = UUID.randomUUID();
    var command = new ProcessAvatarValidationCommand(eventId, older.uploadId(), approved(older));
    results.handle(command);
    results.handle(command);
    results.handle(
        new ProcessAvatarValidationCommand(UUID.randomUUID(), older.uploadId(), approved(older)));
    assertThat(outbox.count()).isEqualTo(1);
    assertThat(inbox.count()).isEqualTo(3);
    assertThat(current().uploadId()).isEqualTo(newer.uploadId());
  }

  @Test
  void expirationCancelsAndDelayedSuccessfulValidationIsOnlyAudit() {
    var candidate = attempt();
    var entity = uploads.findById(candidate.uploadId()).orElseThrow();
    entity.setRequestedAt(Instant.now().minusSeconds(90000));
    entity.setUrlExpiresAt(Instant.now().minusSeconds(89000));
    entity.setConfirmationDeadline(Instant.now().minusSeconds(1));
    uploads.saveAndFlush(entity);
    expire.handle(new ExpireAvatarUploadCommand(candidate.uploadId()));
    assertThat(uploadPort.findById(candidate.uploadId()).orElseThrow().statusReason())
        .isEqualTo("NO_CONFIRMATION");
    approve(uploadPort.findById(candidate.uploadId()).orElseThrow());
    assertThat(uploadPort.findCurrent(new Username("testuser"))).isEmpty();
    assertThat(outbox.count()).isEqualTo(1);
    assertThat(uploadPort.findById(candidate.uploadId()).orElseThrow().validation()).isNotNull();
  }

  @Test
  void lateApprovalBeforeExpirationJobCannotReplaceTheCurrentAvatar() {
    var previous = attempt();
    approve(previous);
    var candidate = attempt();
    var entity = uploads.findById(candidate.uploadId()).orElseThrow();
    entity.setRequestedAt(Instant.now().minusSeconds(90000));
    entity.setUrlExpiresAt(Instant.now().minusSeconds(89000));
    entity.setConfirmationDeadline(Instant.now().minusSeconds(1));
    uploads.saveAndFlush(entity);
    approve(candidate);
    assertThat(current().uploadId()).isEqualTo(previous.uploadId());
    var late = uploadPort.findById(candidate.uploadId()).orElseThrow();
    assertThat(late.cancelledAt()).isNotNull();
    assertThat(late.validation()).isNotNull();
    assertThat(outbox.count()).isEqualTo(1);
    assertThat(json.readTree(outbox.findAll().getFirst().getPayload()).get("upload_id").asString())
        .isEqualTo(candidate.uploadId().toString());
  }

  @Test
  void rollsBackAvatarReplacementWhenCleanupCannotBeRecorded() {
    var older = attempt();
    approve(older);
    var newer = attempt();
    doThrow(new IllegalStateException("Outbox temporarily unavailable"))
        .when(cleanup)
        .recordAvatarDeletionAndEnqueueRequest(any());
    assertThatThrownBy(() -> approve(newer)).isInstanceOf(IllegalStateException.class);
    assertThat(current().uploadId()).isEqualTo(older.uploadId());
    assertThat(uploadPort.findById(newer.uploadId()).orElseThrow().status())
        .isEqualTo(AvatarUploadStatus.UNCONFIRMED);
    assertThat(inbox.count()).isEqualTo(1);
  }

  @Test
  void consumesWorkerJsonAndRejectsConflictingResultsWithoutOverwritingAvatar() {
    var candidate = attempt();
    UUID eventId = UUID.randomUUID();
    listener.onValidation(message(candidate, eventId, "APPROVED"));
    listener.onValidation(message(candidate, eventId, "APPROVED"));
    assertThat(current().validation().target().name()).isEqualTo("avatars/" + candidate.uploadId());
    assertThatThrownBy(
            () -> listener.onValidation(message(candidate, UUID.randomUUID(), "REJECTED")))
        .isInstanceOf(AmqpRejectAndDontRequeueException.class);
    assertThat(current().uploadId()).isEqualTo(candidate.uploadId());
    assertThat(inbox.count()).isEqualTo(1);
  }

  @Test
  void eventIdCannotBeReusedForAnotherUpload() {
    var first = attempt();
    var second = attempt();
    UUID eventId = UUID.randomUUID();
    results.handle(new ProcessAvatarValidationCommand(eventId, first.uploadId(), approved(first)));
    assertThatThrownBy(
            () ->
                results.handle(
                    new ProcessAvatarValidationCommand(
                        eventId, second.uploadId(), approved(second))))
        .isInstanceOf(com.discordia.user.domain.exception.InvalidAvatarValidationException.class);
    assertThat(uploadPort.findById(second.uploadId()).orElseThrow().status())
        .isEqualTo(AvatarUploadStatus.UNCONFIRMED);
    assertThat(inbox.count()).isEqualTo(1);
  }

  @Test
  void approvalAfterLogicalAccountDeletionPreservesTheNormalWorkflow() {
    var candidate = attempt();
    var user = users.findByUsername("testuser").orElseThrow();
    user.setDeletedAt(Instant.now());
    users.saveAndFlush(user);
    approve(candidate);
    assertThat(uploadPort.findById(candidate.uploadId()).orElseThrow().status())
        .isEqualTo(AvatarUploadStatus.VALID);
    assertThat(uploadPort.findCurrent(new Username("testuser"))).isPresent();
    assertThat(outbox.count()).isZero();
  }

  @Test
  void sameEventIdRacingAcrossOwnersCannotOverwriteReceipt() throws Exception {
    var first = attempt();
    userService.createUser("other-avatar@example.com", "otheruser", "Password123");
    var secondId =
        request
            .handle(
                new RequestAvatarUploadCommand("otheruser", new Username("otheruser"), "image/png"))
            .uploadId();
    var second = uploadPort.findById(secondId).orElseThrow();
    UUID eventId = UUID.randomUUID();
    var start = new CountDownLatch(1);
    int accepted = 0;
    try (var executor = Executors.newFixedThreadPool(2)) {
      var futures = new ArrayList<Future<Void>>();
      for (var candidate : List.of(first, second)) {
        futures.add(
            executor.submit(
                () -> {
                  start.await();
                  results.handle(
                      new ProcessAvatarValidationCommand(
                          eventId, candidate.uploadId(), approved(candidate)));
                  return null;
                }));
      }
      start.countDown();
      for (var future : futures) {
        try {
          future.get(20, TimeUnit.SECONDS);
          accepted++;
        } catch (ExecutionException exception) {
          assertThat(exception.getCause())
              .isInstanceOfAny(
                  com.discordia.user.domain.exception.InvalidAvatarValidationException.class,
                  org.springframework.dao.DataIntegrityViolationException.class);
        }
      }
    }
    assertThat(accepted).isEqualTo(1);
    assertThat(inbox.count()).isEqualTo(1);
    var receipt = inbox.findById(eventId).orElseThrow();
    assertThat(uploadPort.findById(receipt.getUploadId()).orElseThrow().status())
        .isEqualTo(AvatarUploadStatus.VALID);
    assertThat(uploads.findAll())
        .extracting(AvatarUploadEntity::getStatus)
        .containsExactlyInAnyOrder("VALID", "UNCONFIRMED");
  }

  @Test
  void brokerConsumerRemainsStoppedInTests() {
    assertThat(listenerRegistry.getListenerContainers())
        .allSatisfy(container -> assertThat(container.isRunning()).isFalse());
  }

  private SignedUploadUrl requestUpload() {
    return request.handle(
        new RequestAvatarUploadCommand("testuser", new Username("testuser"), "image/png"));
  }

  private AvatarUpload attempt() {
    return uploadPort.findById(requestUpload().uploadId()).orElseThrow();
  }

  private AvatarUpload current() {
    return uploadPort.findCurrent(new Username("testuser")).orElseThrow();
  }

  private void approve(AvatarUpload attempt) {
    results.handle(
        new ProcessAvatarValidationCommand(
            UUID.randomUUID(), attempt.uploadId(), approved(attempt)));
  }

  private Message message(AvatarUpload upload, UUID eventId, String outcome) {
    var body = new LinkedHashMap<String, Object>();
    body.put("event_id", eventId);
    body.put("event_type", "AvatarValidationCompleted.v1");
    body.put("upload_id", upload.uploadId());
    body.put("outcome", outcome);
    body.put("source_bucket", upload.pendingBucket());
    body.put("source_object", upload.pendingObject());
    body.put("source_generation", 10);
    body.put("uploaded_at", "2026-10-03T12:00:01Z");
    body.put("validated_at", "2026-10-03T12:00:02Z");
    if (outcome.equals("APPROVED")) {
      body.put("validated_bucket", "discordia-test-validated");
      body.put("validated_object", "avatars/" + upload.uploadId());
      body.put("validated_generation", 20);
      body.put("content_type", "image/png");
      body.put("size_bytes", 100);
    } else body.put("reason", "INVALID_IMAGE");
    return new Message(json.writeValueAsBytes(body), new MessageProperties());
  }
}
