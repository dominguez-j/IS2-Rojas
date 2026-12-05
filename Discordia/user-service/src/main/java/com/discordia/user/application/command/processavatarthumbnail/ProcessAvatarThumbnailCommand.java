package com.discordia.user.application.command.processavatarthumbnail;

import com.discordia.user.domain.model.valueObject.AvatarThumbnailResult;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

public record ProcessAvatarThumbnailCommand(
    UUID eventId, UUID uploadId, AvatarThumbnailResult result, Instant completedAt) {
  public ProcessAvatarThumbnailCommand {
    Objects.requireNonNull(eventId);
    Objects.requireNonNull(uploadId);
    Objects.requireNonNull(result);
    Objects.requireNonNull(completedAt);
  }
}
