package com.discordia.bis.application.command.thumbnail.admitThumbnail;

import com.discordia.bis.application.exception.MessageConflict;
import com.discordia.bis.application.model.valueObject.*;
import com.discordia.bis.application.port.out.*;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@ConditionalOnExpression("${bis.validation.enabled:false} || ${bis.thumbnail.enabled:false}")
public final class AdmitThumbnailHandlerImpl implements AdmitThumbnailHandler {
  private final ConfigVault config;
  private final ThumbnailRepository thumbnails;
  private final TaskRepository tasks;
  private final PayloadService payloads;
  private final TimeProvider clock;

  @Override
  public boolean handle(ThumbnailAdmission admission) {
    if (!config.thumbnailEnabled()) return false;
    var candidate =
        admission.createJob(
            new ThumbnailRecipe(
                config.thumbnailMaxDimension(),
                config.thumbnailQuality(),
                config.thumbnailMaxBytes()));
    boolean created = thumbnails.insertIfAbsent(candidate);
    var recorded = thumbnails.find(admission.uploadId()).orElseThrow(MessageConflict::new);
    if (!admission.matches(recorded)) throw new MessageConflict();
    if (!created) return false;
    tasks.enqueueTask(
        recorded.taskKey(),
        TaskKind.GENERATE_THUMBNAIL,
        payloads.buildPayloadFromUuid("upload_id", admission.uploadId()),
        clock.now());
    return true;
  }
}
