package com.discordia.bis.application.usecase.thumbnail.prepareThumbnail;

import com.discordia.bis.application.exception.MessageConflict;
import com.discordia.bis.application.model.valueObject.*;
import com.discordia.bis.application.port.out.*;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "bis.thumbnail.enabled", havingValue = "true")
public final class PrepareThumbnailUseCaseImpl implements PrepareThumbnailUseCase {
  private final TransactionManager transactions;
  private final UploadControlRepository uploads;
  private final ThumbnailRepository thumbnails;
  private final TaskRepository tasks;
  private final PayloadService payloads;
  private final ConfigVault config;
  private final TimeProvider clock;

  @Override
  public Optional<ThumbnailJob> handle(TaskClaim claim, ThumbnailStage stage) {
    if (!config.thumbnailEnabled()) return Optional.empty();
    return transactions.transact(
        () -> {
          if (claim.kind() != TaskKind.GENERATE_THUMBNAIL) throw new MessageConflict();
          var id = payloads.getUuidFromPayload(claim.payload(), "upload_id");
          var control = uploads.lockById(id).orElseThrow(MessageConflict::new);
          var task = tasks.getByIdAndTokenIfOwned(claim.taskId(), claim.token());
          if (task.isEmpty()) return Optional.empty();
          var job = thumbnails.find(id).orElseThrow(MessageConflict::new);
          job.requireClaim(task.orElseThrow(), claim);
          if (job.terminal()) {
            tasks.markTaskCompleted(claim.taskId(), claim.token());
            return Optional.empty();
          }
          if (control.cancelled()) {
            if (tasks.markTaskCompleted(claim.taskId(), claim.token()))
              thumbnails.save(job.cancelled(clock.now()));
            return Optional.empty();
          }
          if (stage == ThumbnailStage.TRANSFORM
              && !tasks.extendTokenDurationForTask(
                  claim.taskId(), claim.token(), config.thumbnailLease())) return Optional.empty();
          if (stage == ThumbnailStage.WRITE) {
            job = job.writing();
            thumbnails.save(job);
          }
          return Optional.of(job);
        });
  }
}
