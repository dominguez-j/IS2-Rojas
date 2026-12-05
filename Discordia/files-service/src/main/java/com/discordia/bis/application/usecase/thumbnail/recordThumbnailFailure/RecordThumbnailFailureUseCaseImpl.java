package com.discordia.bis.application.usecase.thumbnail.recordThumbnailFailure;

import com.discordia.bis.application.exception.MessageConflict;
import com.discordia.bis.application.model.valueObject.*;
import com.discordia.bis.application.model.valueObject.TaskClaim;
import com.discordia.bis.application.port.out.*;
import com.discordia.bis.application.result.MutationResult;
import com.discordia.bis.application.usecase.thumbnail.publishThumbnailResult.PublishThumbnailResultUseCase;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "bis.thumbnail.enabled", havingValue = "true")
public final class RecordThumbnailFailureUseCaseImpl implements RecordThumbnailFailureUseCase {
  private final TransactionManager transactions;
  private final UploadControlRepository uploads;
  private final ThumbnailRepository thumbnails;
  private final TaskRepository tasks;
  private final PayloadService payloads;
  private final TimeProvider clock;
  private final PublishThumbnailResultUseCase publish;

  @Override
  public MutationResult handle(TaskClaim claim, Optional<String> permanentReason) {
    return transactions.transact(
        () -> {
          var id = payloads.getUuidFromPayload(claim.payload(), "upload_id");
          var control = uploads.lockById(id).orElseThrow(MessageConflict::new);
          var job = thumbnails.find(id).orElseThrow(MessageConflict::new);
          var task = tasks.getByIdAndTokenIfOwned(claim.taskId(), claim.token());
          if (task.isEmpty()) return new MutationResult(false);
          job.requireClaim(task.orElseThrow(), claim);
          boolean finish = permanentReason.isPresent() || control.cancelled() || job.terminal();
          boolean recorded =
              finish
                  ? tasks.markTaskCompleted(claim.taskId(), claim.token())
                  : tasks.recordFailure(claim.taskId(), claim.token());
          if (!recorded) return new MutationResult(false);
          if (job.terminal()) return new MutationResult(true);
          if (control.cancelled()) {
            thumbnails.save(job.cancelled(clock.now()));
            return new MutationResult(true);
          }
          var current = tasks.getById(claim.taskId()).orElseThrow(MessageConflict::new);
          if (permanentReason.isPresent() || current.state() == WorkerTaskState.EXHAUSTED) {
            var terminal =
                job.failed(permanentReason.orElse("TECHNICAL_ATTEMPTS_EXHAUSTED"), clock.now());
            thumbnails.save(terminal);
            publish.handle(terminal);
          }
          return new MutationResult(true);
        });
  }
}
