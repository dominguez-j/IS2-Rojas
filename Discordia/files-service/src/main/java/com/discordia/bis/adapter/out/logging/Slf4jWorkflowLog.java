package com.discordia.bis.adapter.out.logging;

import com.discordia.bis.application.model.valueObject.PendingEvent;
import com.discordia.bis.application.model.valueObject.TaskClaim;
import com.discordia.bis.application.port.out.ConfigVault;
import com.discordia.bis.application.port.out.WorkflowLog;
import com.discordia.bis.application.usecase.validation.validateImage.ValidateImage;
import com.discordia.bis.domain.model.ImageValidation;
import java.util.LinkedHashMap;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** IDs are application correlation, not fabricated distributed trace/span identifiers. */
@Slf4j
@Component
@ConditionalOnExpression(ConfigVault.OUTBOX_FLOWS)
public final class Slf4jWorkflowLog implements WorkflowLog {
  @Override
  public void validationStarted(ValidateImage validation) {
    log.atInfo()
        .addKeyValue("event.action", "image.validation.started")
        .addKeyValue("upload_id", validation.upload().id())
        .log("Image validation prepared; starting GCS read and content inspection");
  }

  @Override
  public void promotionStarted(ValidateImage validation, UUID promotionId) {
    log.atInfo()
        .addKeyValue("event.action", "image.promotion.started")
        .addKeyValue("upload_id", validation.upload().id())
        .addKeyValue("promotion_id", promotionId)
        .log("Image copy to validated storage starting");
  }

  @Override
  public void promotionRecorded(ValidateImage validation, UUID promotionId) {
    afterCommit(
        () ->
            log.atInfo()
                .addKeyValue("event.action", "image.promotion.recorded")
                .addKeyValue("upload_id", validation.upload().id())
                .addKeyValue("promotion_id", promotionId)
                .log("Image copy verified and destination generation recorded"));
  }

  @Override
  public void deletionCompleted(TaskClaim claim) {
    afterCommit(
        () ->
            log.atInfo()
                .addKeyValue("event.action", "image.deletion.completed")
                .addKeyValue("event.outcome", "success")
                .addKeyValue("task_id", claim.taskId())
                .log("Authorized image versions removed and completion recorded"));
  }

  @Override
  public void deletionFailed(TaskClaim claim, RuntimeException failure, boolean exhausted) {
    var entry =
        (exhausted ? log.atError() : log.atWarn())
            .addKeyValue("event.action", "image.deletion.failed")
            .addKeyValue("task_id", claim.taskId())
            .addKeyValue(
                "error.code",
                exhausted ? "DELETION_ATTEMPTS_EXHAUSTED" : "DELETION_TECHNICAL_FAILURE")
            .addKeyValue("error.type", failure.getClass().getSimpleName());
    FailureDiagnostics.describe(failure).forEach(entry::addKeyValue);
    entry
        .addKeyValue("event.outcome", exhausted ? "technical_failure" : "retry")
        .addKeyValue("retry_scheduled", !exhausted)
        .log(
            exhausted
                ? "Deletion exhausted five technical attempts; a new deletion request is required"
                : "Deletion attempt failed; durable retry scheduled with backoff");
  }

  @Override
  public void validationCompleted(ValidateImage validation, ImageValidation result) {
    afterCommit(
        () ->
            log.atInfo()
                .addKeyValue("event.action", "image.validation.completed")
                .addKeyValue("event.outcome", result.getOutcome().name())
                .addKeyValue("upload_id", validation.upload().id())
                .addKeyValue("event.reason", result.getReason().orElse("ACCEPTED"))
                .log("Image validation completed"));
  }

  @Override
  public void validationFailed(
      ValidateImage validation, RuntimeException failure, boolean exhausted) {
    var entry =
        (exhausted ? log.atError() : log.atWarn())
            .addKeyValue("event.action", "image.validation.failed")
            .addKeyValue("event.outcome", "technical_failure")
            .addKeyValue("upload_id", validation.upload().id())
            .addKeyValue("error.type", failure.getClass().getSimpleName())
            .addKeyValue(
                "error.code",
                exhausted ? "VALIDATION_ATTEMPTS_EXHAUSTED" : "VALIDATION_TECHNICAL_FAILURE")
            .addKeyValue("retry_scheduled", !exhausted);
    FailureDiagnostics.describe(failure).forEach(entry::addKeyValue);
    entry.log(
        exhausted
            ? "Validation exhausted five technical attempts; inspect the retained failure before recovery"
            : "Validation attempt failed; durable retry scheduled with backoff");
  }

  @Override
  public void publicationConfirmed(PendingEvent event, TaskClaim claim) {
    afterCommit(
        () ->
            log.atInfo()
                .addKeyValue("event.action", "outbox.publication.confirmed")
                .addKeyValue("event.outcome", "success")
                .addKeyValue("event_id", event.id())
                .addKeyValue("task_id", claim.taskId())
                .log("Broker publication confirmed and recorded"));
  }

  @Override
  public void publicationFailed(TaskClaim claim, RuntimeException failure, boolean exhausted) {
    var entry =
        (exhausted ? log.atError() : log.atWarn())
            .addKeyValue("event.action", "outbox.publication.failed")
            .addKeyValue("event.outcome", "technical_failure")
            .addKeyValue("task_id", claim.taskId())
            .addKeyValue("error.type", failure.getClass().getSimpleName())
            .addKeyValue(
                "error.code",
                exhausted ? "PUBLICATION_ATTEMPTS_EXHAUSTED" : "PUBLICATION_TECHNICAL_FAILURE")
            .addKeyValue("retry_scheduled", !exhausted);
    FailureDiagnostics.describe(failure).forEach(entry::addKeyValue);
    entry.log(
        exhausted
            ? "Publication exhausted five technical attempts; the event remains pending for recovery"
            : "Publication attempt failed; durable retry scheduled with the same event identity");
  }

  @Override
  public void thumbnailFailed(TaskClaim claim, RuntimeException failure, String stage) {
    var entry =
        log.atWarn()
            .addKeyValue("event.action", "thumbnail.failed")
            .addKeyValue("task_id", claim.taskId())
            .addKeyValue("operation_stage", stage)
            .addKeyValue("error.code", "THUMBNAIL_ATTEMPT_FAILED")
            .addKeyValue("error.type", failure.getClass().getSimpleName());
    var diagnostics = new LinkedHashMap<>(FailureDiagnostics.describe(failure));
    diagnostics.putIfAbsent("event.reason", "TECHNICAL_FAILURE");
    diagnostics.forEach(entry::addKeyValue);
    entry.log("Thumbnail attempt failed; durable failure result recorded");
  }

  private static void afterCommit(Runnable message) {
    if (!TransactionSynchronizationManager.isSynchronizationActive()
        || !TransactionSynchronizationManager.isActualTransactionActive()) {
      message.run();
      return;
    }
    TransactionSynchronizationManager.registerSynchronization(
        new TransactionSynchronization() {
          @Override
          public void afterCommit() {
            message.run();
          }
        });
  }
}
