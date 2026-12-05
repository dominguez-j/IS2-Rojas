package com.discordia.bis.application.usecase.messageUpload.cleanup;

import com.discordia.bis.application.exception.AttachmentFenceConflict;
import com.discordia.bis.application.model.MessageUploadReservation;
import com.discordia.bis.application.port.out.AttachmentCleanupDispatch;
import com.discordia.bis.application.port.out.AttachmentCleanupExecutionRepository;
import com.discordia.bis.application.port.out.AttachmentCleanupExecutionRepository.Work;
import com.discordia.bis.application.port.out.AttachmentCleanupSignalPublisher;
import com.discordia.bis.application.port.out.AttachmentCleanupStorage;
import com.discordia.bis.application.port.out.AttachmentCleanupStorage.LiveObject;
import com.discordia.bis.application.port.out.ConfigVault;
import com.discordia.bis.application.port.out.LinkedAttachmentDeletionRepository.Record;
import com.discordia.bis.application.port.out.MessageUploadReservationRepository;
import com.discordia.bis.application.port.out.TransactionManager;
import com.discordia.bis.domain.model.valueObject.ObjectVersion;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "bis.message-upload.cleanup.enabled", havingValue = "true")
public final class ExecuteAttachmentCleanupUseCaseImpl implements ExecuteAttachmentCleanupUseCase {
  private final TransactionManager transactions;
  private final AttachmentCleanupExecutionRepository work;
  private final MessageUploadReservationRepository reservations;
  private final AttachmentCleanupSignalPublisher publisher;
  private final AttachmentCleanupStorage storage;
  private final AttachmentCleanupDispatch dispatch;
  private final Optional<LinkedAttachmentDeletionUseCase> linkedDeletions;

  @Override
  public void handle(UUID uploadId) {
    var execution =
        transactions.transact(
            () ->
                work.claimExecution(uploadId)
                    .map(
                        claim ->
                            new Execution(
                                claim, reservations.findByUploadId(uploadId).orElseThrow())));
    execution.ifPresentOrElse(
        this::perform,
        () ->
            transactions
                .transact(() -> work.executionDelay(uploadId))
                .ifPresent(delay -> publisher.publish(uploadId, delay)));
  }

  private void perform(Execution execution) {
    var claim = execution.work();
    try {
      performEffect(execution);
    } catch (RuntimeException failure) {
      var retry =
          transactions.transact(() -> work.fail(claim).map(next -> completeLinked(claim, next)));
      retry.ifPresent(
          completion -> {
            var exhausted = claim.failures() + 1 >= ConfigVault.TECHNICAL_ATTEMPT_LIMIT;
            (exhausted ? log.atError() : log.atWarn())
                .addKeyValue("event.action", operation(claim))
                .addKeyValue(
                    "error.code",
                    exhausted
                        ? "ATTACHMENT_CLEANUP_ATTEMPTS_EXHAUSTED"
                        : "ATTACHMENT_CLEANUP_RETRY")
                .addKeyValue("error.type", failure.getClass().getSimpleName())
                .addKeyValue("upload_id", claim.uploadId())
                .log("Attachment cleanup effect failed");
            afterCommit(claim.uploadId(), completion);
          });
      return;
    }
    var completion = transactions.transact(() -> completeLinked(claim, work.complete(claim)));
    afterCommit(claim.uploadId(), completion);
  }

  private Completion completeLinked(Work claim, boolean next) {
    return new Completion(
        next,
        linkedDeletions.map(deletion -> deletion.complete(claim.uploadId())).orElseGet(List::of));
  }

  private void afterCommit(UUID uploadId, Completion completion) {
    linkedDeletions.ifPresent(deletion -> completion.results().forEach(deletion::publish));
    if (completion.next()) dispatch.wake(uploadId);
  }

  private void performEffect(Execution execution) {
    var claim = execution.work();
    var reservation = execution.reservation();
    if (claim.generation().isEmpty()) {
      publisher.requestClosure(reservation, claim.eligibleAt());
      return;
    }
    var generation = claim.generation().orElseThrow();
    var bucket = generation.bucket();
    var key = reservation.objectKey();
    long fence = ensureFence(claim, reservation, bucket, key);
    if (generation.number() == 0) return;
    if (generation.number() == fence) throw new AttachmentFenceConflict();
    storage.delete(new ObjectVersion(bucket, key, generation.number()));
    if (storage.observe(bucket, key, claim.uploadId()).filter(LiveObject::fence).isEmpty())
      throw new AttachmentFenceConflict();
  }

  private long ensureFence(
      Work claim, MessageUploadReservation reservation, String bucket, String key) {
    var known = reservation.finalization().map(value -> value.object());
    if (!reservation.closed() || known.filter(value -> !value.bucket().equals(bucket)).isPresent())
      throw new AttachmentFenceConflict();
    var live = storage.observe(bucket, key, claim.uploadId());
    if (live.isPresent()) {
      var observed = live.orElseThrow();
      if (observed.fence()) return observed.generation();
      boolean reserved =
          known.isEmpty() || known.orElseThrow().generation() == observed.generation();
      // Commit proof before a replacement can hide the live object from a retried worker.
      if (!transactions.transact(
          () -> work.preserveObservedGeneration(claim, observed.generation(), reserved)))
        throw new AttachmentFenceConflict();
      return storage.installFence(
          bucket, key, claim.uploadId(), OptionalLong.of(observed.generation()));
    }
    return storage.installFence(bucket, key, claim.uploadId(), OptionalLong.empty());
  }

  private static String operation(Work work) {
    return work.generation()
        .map(
            generation ->
                generation.number() == 0 ? "attachment.cleanup.fence" : "attachment.cleanup.delete")
        .orElse("attachment.cleanup.close");
  }

  private record Execution(Work work, MessageUploadReservation reservation) {}

  private record Completion(boolean next, List<Record> results) {}
}
