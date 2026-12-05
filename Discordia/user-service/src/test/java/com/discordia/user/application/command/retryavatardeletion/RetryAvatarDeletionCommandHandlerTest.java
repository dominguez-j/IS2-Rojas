package com.discordia.user.application.command.retryavatardeletion;

import static com.discordia.user.AvatarTestFixtures.*;
import static org.mockito.Mockito.*;

import com.discordia.user.application.port.out.AvatarDeletionDispatchPort;
import com.discordia.user.domain.model.AvatarDeletion;
import com.discordia.user.domain.port.out.AvatarDeletionRepositoryPort;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;

class RetryAvatarDeletionCommandHandlerTest {
  private final AvatarDeletionRepositoryPort repository = mock(AvatarDeletionRepositoryPort.class);
  private final AvatarDeletionDispatchPort dispatch = mock(AvatarDeletionDispatchPort.class);

  @Test
  void doesNotCreateAnotherCycleWhileThePreviousMessageIsUnpublished() {
    var upload = upload(1);
    var deletion =
        AvatarDeletion.requested(
            upload.applyImageValidationResult(rejected(upload), false), NOW, Duration.ofHours(24));
    when(repository.lockById(deletion.deletionId())).thenReturn(Optional.of(deletion));
    var handler =
        new RetryAvatarDeletionCommandHandlerImpl(
            repository,
            dispatch,
            Clock.fixed(deletion.retryAfter(), ZoneOffset.UTC),
            Duration.ofHours(24));
    handler.handle(new RetryAvatarDeletionCommand(deletion.deletionId()));
    verify(repository, never()).save(any());
    verify(dispatch, never()).enqueue(any());
  }

  @Test
  void ignoresMissingDeletions() {
    new RetryAvatarDeletionCommandHandlerImpl(
            repository, dispatch, Clock.systemUTC(), Duration.ofHours(24))
        .handle(new RetryAvatarDeletionCommand(UUID.randomUUID()));
    verifyNoInteractions(dispatch);
  }
}
