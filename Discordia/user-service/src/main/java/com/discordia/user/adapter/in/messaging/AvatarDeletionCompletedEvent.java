package com.discordia.user.adapter.in.messaging;

import static com.discordia.user.domain.contract.AvatarContractVault.*;

import com.discordia.user.application.command.confirmavatardeletion.ConfirmAvatarDeletionCommand;
import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.UUID;

public record AvatarDeletionCompletedEvent(
    @NotNull UUID event_id,
    @NotBlank @Pattern(regexp = DELETION_COMPLETED_PATTERN) String event_type,
    @NotNull UUID deletion_id,
    @NotNull UUID upload_id,
    @Positive long request_no,
    @NotBlank @Pattern(regexp = COMPLETED) String outcome,
    @NotNull Instant completed_at) {

  public ConfirmAvatarDeletionCommand toCommand() {
    return new ConfirmAvatarDeletionCommand(
        event_id, deletion_id, upload_id, request_no, completed_at);
  }
}
