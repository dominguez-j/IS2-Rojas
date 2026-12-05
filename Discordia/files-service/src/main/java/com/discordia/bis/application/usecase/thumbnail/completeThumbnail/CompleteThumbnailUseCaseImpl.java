package com.discordia.bis.application.usecase.thumbnail.completeThumbnail;

import com.discordia.bis.application.exception.MessageConflict;
import com.discordia.bis.application.model.valueObject.*;
import com.discordia.bis.application.port.out.*;
import com.discordia.bis.application.result.MutationResult;
import com.discordia.bis.application.usecase.thumbnail.publishThumbnailResult.PublishThumbnailResultUseCase;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "bis.thumbnail.enabled", havingValue = "true")
public final class CompleteThumbnailUseCaseImpl implements CompleteThumbnailUseCase {
  private final TransactionManager transactions;
  private final UploadControlRepository uploads;
  private final ThumbnailRepository thumbnails;
  private final TaskRepository tasks;
  private final PayloadService payloads;
  private final TimeProvider clock;
  private final PublishThumbnailResultUseCase publish;

  @Override
  public MutationResult handle(TaskClaim claim, ThumbnailOutput output) {
    return transactions.transact(
        () -> {
          var id = payloads.getUuidFromPayload(claim.payload(), "upload_id");
          var control = uploads.lockById(id).orElseThrow(MessageConflict::new);
          var task = tasks.getByIdAndTokenIfOwned(claim.taskId(), claim.token());
          if (task.isEmpty()) return new MutationResult(false);
          var current = thumbnails.find(id).orElseThrow(MessageConflict::new);
          current.requireClaim(task.orElseThrow(), claim);
          if (!tasks.markTaskCompleted(claim.taskId(), claim.token()))
            return new MutationResult(false);
          var job = thumbnails.find(id).orElseThrow(MessageConflict::new);
          if (job.terminal()) return new MutationResult(false);
          var terminal =
              control.cancelled() ? job.cancelled(clock.now()) : job.available(output, clock.now());
          thumbnails.save(terminal);
          if (!control.cancelled()) publish.handle(terminal);
          return new MutationResult(!control.cancelled());
        });
  }
}
