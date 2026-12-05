package com.discordia.user.application.command.processavatarvalidation;

import com.discordia.user.domain.model.valueObject.AvatarValidation;
import java.util.Objects;
import java.util.UUID;

public record ProcessAvatarValidationCommand(
    UUID eventId, UUID uploadId, AvatarValidation validation) {
  public ProcessAvatarValidationCommand {
    Objects.requireNonNull(eventId);
    Objects.requireNonNull(uploadId);
    Objects.requireNonNull(validation);
  }
}
