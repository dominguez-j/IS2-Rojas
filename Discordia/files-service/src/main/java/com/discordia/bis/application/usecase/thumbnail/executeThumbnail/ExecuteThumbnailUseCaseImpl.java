package com.discordia.bis.application.usecase.thumbnail.executeThumbnail;

import com.discordia.bis.application.exception.ThumbnailRejected;
import com.discordia.bis.application.model.valueObject.*;
import com.discordia.bis.application.model.valueObject.TaskClaim;
import com.discordia.bis.application.port.out.*;
import com.discordia.bis.application.usecase.thumbnail.completeThumbnail.CompleteThumbnailUseCase;
import com.discordia.bis.application.usecase.thumbnail.prepareThumbnail.PrepareThumbnailUseCase;
import com.discordia.bis.application.usecase.thumbnail.recordThumbnailFailure.RecordThumbnailFailureUseCase;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
@ConditionalOnProperty(name = "bis.thumbnail.enabled", havingValue = "true")
public final class ExecuteThumbnailUseCaseImpl implements ExecuteThumbnailUseCase {
  private final PrepareThumbnailUseCase prepare;
  private final CompleteThumbnailUseCase complete;
  private final RecordThumbnailFailureUseCase failures;
  private final ThumbnailStorage storage;
  private final ThumbnailTransformer transformer;
  private final WorkflowLog workflowLog;

  @Override
  public void handle(TaskClaim claim) {
    String stage = "PREPARE";
    try {
      var ready = prepare.handle(claim, ThumbnailStage.PREPARE);
      if (ready.isEmpty()) return;
      var job = ready.orElseThrow();
      stage = "RECOVER_EXISTING";
      var existing = storage.find(job);
      ThumbnailOutput output;
      if (existing.isPresent()) output = existing.orElseThrow();
      else {
        stage = "AUTHORIZE_TRANSFORM";
        var renewed = prepare.handle(claim, ThumbnailStage.TRANSFORM);
        if (renewed.isEmpty()) return;
        job = renewed.orElseThrow();
        stage = "TRANSFORM";
        var content = transformer.transform(job);
        stage = "AUTHORIZE_WRITE";
        var writing = prepare.handle(claim, ThumbnailStage.WRITE);
        if (writing.isEmpty()) return;
        stage = "WRITE";
        output = storage.write(writing.orElseThrow(), content);
      }
      stage = "COMPLETE";
      if (complete.handle(claim, output).applied())
        log.atInfo()
            .addKeyValue("event.action", "thumbnail.completed")
            .addKeyValue("upload_id", job.uploadId())
            .addKeyValue("task_id", claim.taskId())
            .addKeyValue("event.outcome", "AVAILABLE")
            .log("Thumbnail completed");
    } catch (RuntimeException failure) {
      var reason =
          failure instanceof ThumbnailRejected rejected
              ? Optional.of(rejected.getReason())
              : Optional.<String>empty();
      if (failures.handle(claim, reason).applied())
        workflowLog.thumbnailFailed(claim, failure, stage);
    }
  }
}
