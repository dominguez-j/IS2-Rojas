package com.discordia.bis.adapter.out.persistence.repository;

import com.discordia.bis.adapter.out.persistence.entity.AttachmentCleanupGenerationId;
import com.discordia.bis.application.model.valueObject.AttachmentClosureResult;
import com.discordia.bis.application.port.out.AttachmentCleanupDispatchRepository;
import com.discordia.bis.application.port.out.AttachmentCleanupExecutionRepository;
import com.discordia.bis.application.port.out.ConfigVault;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
@ConditionalOnProperty(name = "bis.tasks.enabled", havingValue = "true")
public class AttachmentCleanupRepositoryAdapter
    implements AttachmentCleanupDispatchRepository, AttachmentCleanupExecutionRepository {
  private static final String PENDING = "PENDING";

  private final AttachmentCleanupDispatchJpaRepository dispatch;
  private final AttachmentCleanupRecoveryJpaRepository recovery;
  private final AttachmentCleanupGenerationJpaRepository generations;

  @Override
  public List<Claim> claim(Optional<UUID> uploadId, int limit) {
    return dispatch.claim(uploadId.orElse(null), limit, UUID.randomUUID()).stream()
        .map(
            row ->
                new Claim(
                    row.getUploadId(),
                    row.getDispatchToken(),
                    row.getEligibleAt(),
                    row.getClaimedAt()))
        .toList();
  }

  @Override
  public boolean startRecovery() {
    return recovery.startRecovery() == 1;
  }

  @Override
  public boolean confirm(Claim claim) {
    return dispatch.confirm(claim.uploadId(), claim.token()) == 1;
  }

  @Override
  public Optional<Work> claimExecution(UUID uploadId) {
    return dispatch
        .claimExecution(uploadId, UUID.randomUUID())
        .map(
            row ->
                new Work(
                    uploadId,
                    row.getExecutionToken(),
                    row.getEligibleAt(),
                    Optional.ofNullable(row.getGeneration())
                        .map(number -> new Generation(row.getBucket(), number)),
                    row.getExecutionFailures()));
  }

  @Override
  public Optional<Duration> executionDelay(UUID uploadId) {
    return dispatch
        .executionTiming(uploadId)
        .map(row -> Duration.between(row.getDatabaseTime(), row.getReadyAt()))
        .map(delay -> delay.isPositive() ? delay : Duration.ofSeconds(1));
  }

  @Override
  public boolean acceptClosure(UUID uploadId, AttachmentClosureResult result) {
    boolean pending = result == AttachmentClosureResult.NOT_DUE;
    return dispatch.acceptClosure(uploadId, pending ? "AWAITING_CLOSURE" : result.name(), pending)
        == 1;
  }

  @Override
  public boolean enqueueGeneration(UUID uploadId, Generation generation) {
    if (dispatch.lockClosed(uploadId).isEmpty()) return false;
    boolean inserted =
        generations.insertIfAbsent(uploadId, generation.bucket(), generation.number()) == 1;
    if (inserted) dispatch.wakeGeneration(uploadId);
    return inserted;
  }

  @Override
  public boolean preserveObservedGeneration(Work work, long generation, boolean allowNew) {
    if (!owns(work)) return false;
    var bucket = work.generation().orElseThrow().bucket();
    if (!allowNew)
      return generations.existsById(
          new AttachmentCleanupGenerationId(work.uploadId(), bucket, generation));
    generations.insertIfAbsent(work.uploadId(), bucket, generation);
    return true;
  }

  @Override
  public boolean complete(Work work) {
    if (!owns(work)) return false;
    if (work.generation().isEmpty()) {
      // Una respuesta perdida reutiliza la misma solicitud en el próximo barrido.
      dispatch.finish(work.uploadId(), true, 0, 300, false);
      return false;
    }
    markGeneration(work, "DONE");
    return finishGeneration(work);
  }

  @Override
  public Optional<Boolean> fail(Work work) {
    if (!owns(work)) return Optional.empty();
    int failures = work.failures() + 1;
    if (failures < ConfigVault.TECHNICAL_ATTEMPT_LIMIT) {
      dispatch.finish(work.uploadId(), true, failures, 15 * (1 << (failures - 1)), false);
      return Optional.of(true);
    }
    if (work.generation().isEmpty()) {
      dispatch.finish(work.uploadId(), false, failures, 0, true);
      return Optional.of(false);
    }
    markGeneration(work, "FAILED");
    return Optional.of(finishGeneration(work));
  }

  private boolean owns(Work work) {
    return dispatch.lockOwned(work.uploadId(), work.token()).isPresent();
  }

  private boolean finishGeneration(Work work) {
    boolean pending = generations.existsByIdUploadIdAndState(work.uploadId(), PENDING);
    dispatch.finish(work.uploadId(), pending, 0, 0, false);
    return pending;
  }

  private void markGeneration(Work work, String state) {
    var generation = work.generation().orElseThrow();
    var key =
        new AttachmentCleanupGenerationId(
            work.uploadId(), generation.bucket(), generation.number());
    generations
        .findById(key)
        .ifPresent(
            entity -> {
              entity.recordState(state);
              generations.flush();
            });
  }
}
