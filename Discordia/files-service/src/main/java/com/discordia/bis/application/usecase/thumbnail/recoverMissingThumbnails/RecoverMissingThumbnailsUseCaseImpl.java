package com.discordia.bis.application.usecase.thumbnail.recoverMissingThumbnails;

import com.discordia.bis.application.command.thumbnail.admitThumbnail.AdmitThumbnailHandler;
import com.discordia.bis.application.exception.MessageConflict;
import com.discordia.bis.application.model.valueObject.*;
import com.discordia.bis.application.policy.FailureExplanation;
import com.discordia.bis.application.port.out.*;
import com.discordia.bis.application.query.thumbnail.findMissingThumbnails.FindMissingThumbnailsHandler;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.event.Level;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
@ConditionalOnProperty(name = "bis.thumbnail.recovery.enabled", havingValue = "true")
public final class RecoverMissingThumbnailsUseCaseImpl implements RecoverMissingThumbnailsUseCase {
  private final ConfigVault config;
  private final TransactionManager transactions;
  private final TaskRepository tasks;
  private final UploadControlRepository uploads;
  private final ThumbnailRecoveryRepository sources;
  private final FindMissingThumbnailsHandler find;
  private final AdmitThumbnailHandler admit;

  @Override
  public int handle(TaskClaim claim) {
    if (!enabled()) return 0;
    if (claim.kind() != TaskKind.RECOVER_MISSING_THUMBNAILS) throw new MessageConflict();
    int created = 0;
    Optional<UUID> cursor = Optional.empty();
    try {
      while (enabled()) {
        if (!transactions.transact(() -> renew(claim))) return created;
        var page = find.handle(cursor, config.missingThumbnailRecoveryBatchSize());
        if (page.isEmpty()) {
          if (transactions.transact(() -> tasks.markTaskCompleted(claim.taskId(), claim.token())))
            log.atInfo()
                .addKeyValue("event.action", "thumbnail.recovery.completed")
                .addKeyValue("task_id", claim.taskId())
                .addKeyValue("tasks_created", created)
                .log("Missing thumbnail tasks admitted");
          return created;
        }
        for (var candidate : page) {
          int admitted = transactions.transact(() -> admitOne(claim, candidate.uploadId()));
          if (admitted < 0) return created;
          created += admitted;
        }
        cursor = Optional.of(page.getLast().uploadId());
      }
    } catch (RuntimeException failure) {
      var recorded =
          transactions.transact(
              () -> {
                if (!tasks.recordFailure(claim.taskId(), claim.token()))
                  return Optional.<WorkerTask>empty();
                return tasks.getById(claim.taskId());
              });
      if (recorded.isPresent()) {
        boolean exhausted = recorded.orElseThrow().state() == WorkerTaskState.EXHAUSTED;
        var entry =
            log.atLevel(
                    recorded.orElseThrow().state() == WorkerTaskState.EXHAUSTED
                        ? Level.ERROR
                        : Level.WARN)
                .addKeyValue("event.action", "thumbnail.recovery.failed")
                .addKeyValue("task_id", claim.taskId())
                .addKeyValue("error.type", failure.getClass().getSimpleName())
                .addKeyValue("error.code", "THUMBNAIL_RECOVERY_TECHNICAL_FAILURE")
                .addKeyValue("retry_scheduled", !exhausted);
        FailureExplanation.describe(failure).forEach(entry::addKeyValue);
        entry.log(
            exhausted
                ? "Missing thumbnail recovery exhausted its technical attempts; the failed window remains retained"
                : "Missing thumbnail recovery failed; durable retry scheduled with backoff");
      }
    }
    return created;
  }

  private int admitOne(TaskClaim claim, UUID uploadId) {
    var upload = uploads.lockById(uploadId);
    // Orden compartido: upload antes que tarea. Renovar toma el lock de tarea hasta el commit.
    if (!enabled() || !renew(claim)) return -1;
    if (upload.isEmpty() || upload.orElseThrow().cancelled()) return 0;
    return sources
        .findCandidate(uploadId)
        .filter(
            source ->
                source.belongsTo(
                    upload.orElseThrow(), config.pendingBucket(), config.validatedBucket()))
        .map(source -> admit.handle(source) ? 1 : 0)
        .orElse(0);
  }

  private boolean enabled() {
    return config.thumbnailEnabled() && config.recoverMissingThumbnailFeatureEnabled();
  }

  private boolean renew(TaskClaim claim) {
    var owned = tasks.getByIdAndTokenIfOwned(claim.taskId(), claim.token());
    if (owned.isEmpty()) return false;
    var task = owned.orElseThrow();
    if (task.kind() != TaskKind.RECOVER_MISSING_THUMBNAILS
        || !task.payload().equals(claim.payload())) throw new MessageConflict();
    return tasks.extendTokenDurationForTask(claim.taskId(), claim.token(), config.thumbnailLease());
  }
}
