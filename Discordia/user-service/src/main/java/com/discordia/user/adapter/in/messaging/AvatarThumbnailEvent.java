package com.discordia.user.adapter.in.messaging;

import static com.discordia.user.domain.contract.AvatarContractVault.*;

import com.discordia.user.application.command.processavatarthumbnail.ProcessAvatarThumbnailCommand;
import com.discordia.user.domain.model.valueObject.AvatarContentType;
import com.discordia.user.domain.model.valueObject.AvatarObject;
import com.discordia.user.domain.model.valueObject.AvatarThumbnailResult;
import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.UUID;

public record AvatarThumbnailEvent(
    @NotNull UUID event_id,
    @NotBlank @Pattern(regexp = THUMBNAIL_COMPLETED_PATTERN) String event_type,
    @NotNull UUID upload_id,
    @NotNull Instant completed_at,
    @NotBlank @Pattern(regexp = THUMBNAIL_OUTCOME_PATTERN) String outcome,
    @Size(max = MAX_BUCKET_LENGTH) String thumbnail_bucket,
    @Size(max = MAX_OBJECT_LENGTH) String thumbnail_object,
    @Positive Long thumbnail_generation,
    @Pattern(regexp = WEBP) @Size(max = 32) String content_type,
    @Positive @Max(MAX_THUMBNAIL_BYTES) Long size_bytes,
    @Positive @Max(MAX_THUMBNAIL_DIMENSION) Integer width,
    @Positive @Max(MAX_THUMBNAIL_DIMENSION) Integer height,
    @Size(max = 64) String reason) {

  @AssertTrue(message = "Thumbnail outcome fields are inconsistent")
  public boolean isConsistent() {
    if (AVAILABLE.equals(outcome))
      return thumbnail_bucket != null
          && thumbnail_object != null
          && thumbnail_generation != null
          && content_type != null
          && size_bytes != null
          && width != null
          && height != null
          && reason == null;
    if (FAILED.equals(outcome))
      return thumbnail_bucket == null
          && thumbnail_object == null
          && thumbnail_generation == null
          && content_type == null
          && size_bytes == null
          && width == null
          && height == null
          && reason != null
          && !reason.isBlank();
    return false;
  }

  public ProcessAvatarThumbnailCommand toCommand() {
    AvatarThumbnailResult result =
        AVAILABLE.equals(outcome)
            ? AvatarThumbnailResult.available(
                upload_id,
                new AvatarObject(thumbnail_bucket, thumbnail_object, thumbnail_generation),
                new AvatarContentType(content_type),
                size_bytes,
                width,
                height)
            : AvatarThumbnailResult.failed(upload_id, reason);
    return new ProcessAvatarThumbnailCommand(event_id, upload_id, result, completed_at);
  }
}
