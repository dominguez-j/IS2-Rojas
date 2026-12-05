package com.discordia.user.application.command.confirmavatardeletion;

import static com.discordia.user.AvatarTestFixtures.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.discordia.user.domain.exception.InvalidAvatarValidationException;
import com.discordia.user.domain.model.AvatarDeletion;
import com.discordia.user.domain.port.out.*;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;

class ConfirmAvatarDeletionCommandHandlerTest {
  private final AvatarDeletionRepositoryPort repository = mock(AvatarDeletionRepositoryPort.class);
  private final AvatarDeletionInboxPort inbox = mock(AvatarDeletionInboxPort.class);
  private final ConfirmAvatarDeletionCommandHandler handler =
      new ConfirmAvatarDeletionCommandHandlerImpl(
          repository,
          inbox,
          Clock.fixed(NOW.plusSeconds(400), ZoneOffset.UTC),
          mock(com.discordia.user.application.port.out.AvatarDeletionDispatchPort.class));

  @Test
  void rejectsUnknownDeletionWithoutRecordingReceipt() {
    assertThatThrownBy(
            () ->
                handler.handle(
                    new ConfirmAvatarDeletionCommand(
                        UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), 1, NOW)))
        .isInstanceOf(InvalidAvatarValidationException.class);
    verifyNoInteractions(inbox);
  }

  @Test
  void doesNotApplyAnEventIdAlreadyUsedForAnotherDeletion() {
    var upload = upload(1);
    var deletion =
        AvatarDeletion.requested(
            upload.applyImageValidationResult(rejected(upload), false), NOW, Duration.ofHours(24));
    var event = UUID.randomUUID();
    when(repository.lockById(deletion.deletionId())).thenReturn(Optional.of(deletion));
    when(inbox.findProcessedDeletion(event)).thenReturn(Optional.of(UUID.randomUUID()));
    assertThatThrownBy(
            () ->
                handler.handle(
                    new ConfirmAvatarDeletionCommand(
                        event,
                        deletion.deletionId(),
                        deletion.uploadId(),
                        1,
                        deletion.notBefore())))
        .isInstanceOf(InvalidAvatarValidationException.class);
    verify(repository, never()).save(any());
    verify(inbox, never()).recordProcessed(any(), any(), any());
  }
}
