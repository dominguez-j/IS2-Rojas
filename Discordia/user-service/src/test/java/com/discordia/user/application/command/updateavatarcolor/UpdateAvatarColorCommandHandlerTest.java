package com.discordia.user.application.command.updateavatarcolor;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.discordia.user.application.service.AvatarProfileAccess;
import com.discordia.user.domain.exception.*;
import com.discordia.user.domain.model.AvatarSettings;
import com.discordia.user.domain.model.valueObject.*;
import com.discordia.user.domain.port.out.*;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class UpdateAvatarColorCommandHandlerTest {
  private final AvatarUploadRepositoryPort uploads = mock(AvatarUploadRepositoryPort.class);
  private final AvatarSettingsRepositoryPort settings = mock(AvatarSettingsRepositoryPort.class);
  private final UpdateAvatarColorCommandHandler handler =
      new UpdateAvatarColorCommandHandlerImpl(mock(AvatarProfileAccess.class), uploads, settings);
  private final Username owner = new Username("testuser");

  @Test
  void updatesColorWithoutResettingRemovalWatermark() {
    when(uploads.lockOwner(owner)).thenReturn(true);
    when(settings.findByOwner(owner)).thenReturn(Optional.of(new AvatarSettings(owner, null, 7)));
    handler.handle(new UpdateAvatarColorCommand("testuser", owner, "#aabbcc"));
    var captor = ArgumentCaptor.forClass(AvatarSettings.class);
    verify(settings).save(captor.capture());
    assertThat(captor.getValue().removedThroughSequence()).isEqualTo(7);
    assertThat(captor.getValue().fallbackColor().value()).isEqualTo("#AABBCC");
  }

  @Test
  void rejectsInvalidColorAndInactiveOwnerWithoutSaving() {
    assertThatThrownBy(() -> handler.handle(new UpdateAvatarColorCommand("testuser", owner, "red")))
        .isInstanceOf(InvalidAvatarColorException.class);
    assertThatThrownBy(
            () -> handler.handle(new UpdateAvatarColorCommand("testuser", owner, "#123456")))
        .isInstanceOf(ProfileNotFoundException.class);
    verifyNoInteractions(settings);
  }
}
