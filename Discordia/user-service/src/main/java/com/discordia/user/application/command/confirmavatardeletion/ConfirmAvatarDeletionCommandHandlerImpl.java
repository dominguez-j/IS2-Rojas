package com.discordia.user.application.command.confirmavatardeletion;

import com.discordia.user.application.port.out.AvatarDeletionDispatchPort;
import com.discordia.user.domain.exception.InvalidAvatarValidationException;
import com.discordia.user.domain.port.out.AvatarDeletionInboxPort;
import com.discordia.user.domain.port.out.AvatarDeletionRepositoryPort;
import java.time.Clock;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
public final class ConfirmAvatarDeletionCommandHandlerImpl
    implements ConfirmAvatarDeletionCommandHandler {
  private final AvatarDeletionRepositoryPort deletions;
  private final AvatarDeletionInboxPort inbox;
  private final Clock clock;
  private final AvatarDeletionDispatchPort dispatch;

  @Override
  public void handle(ConfirmAvatarDeletionCommand command) {
    var deletion =
        deletions
            .lockById(command.deletionId())
            .orElseThrow(() -> new InvalidAvatarValidationException("Unknown avatar deletion"));
    var receipt = inbox.findProcessedDeletion(command.eventId());
    if (receipt.isPresent() && !receipt.get().equals(command.deletionId()))
      throw new InvalidAvatarValidationException("Event ID reused for another deletion");
    if (!dispatch.wasRequested(command.deletionId(), command.requestNumber()))
      throw new InvalidAvatarValidationException("Unknown deletion request number");
    var completed =
        deletion.complete(
            command.uploadId(), command.requestNumber(), command.completedAt(), clock.instant());
    if (receipt.isPresent()) return;
    if (completed != deletion) deletions.save(completed);
    inbox.recordProcessed(command.eventId(), command.deletionId(), clock.instant());
  }
}
