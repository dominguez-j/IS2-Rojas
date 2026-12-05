package com.discordia.user.application.command.retryavatardeletion;

import com.discordia.user.application.port.out.AvatarDeletionDispatchPort;
import com.discordia.user.domain.port.out.AvatarDeletionRepositoryPort;
import java.time.Clock;
import java.time.Duration;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
public final class RetryAvatarDeletionCommandHandlerImpl
    implements RetryAvatarDeletionCommandHandler {
  private final AvatarDeletionRepositoryPort deletions;
  private final AvatarDeletionDispatchPort dispatch;
  private final Clock clock;
  private final Duration interval;

  @Override
  public void handle(RetryAvatarDeletionCommand command) {
    var found = deletions.lockById(command.deletionId());
    if (found.isEmpty()) return;
    var current = found.get();
    var next =
        current.retry(
            clock.instant(), dispatch.publishedAt(current.eventId()).orElse(null), interval);
    if (next == current) return;
    deletions.save(next);
    if (next.requestNumber() > current.requestNumber()) dispatch.enqueue(next);
  }
}
