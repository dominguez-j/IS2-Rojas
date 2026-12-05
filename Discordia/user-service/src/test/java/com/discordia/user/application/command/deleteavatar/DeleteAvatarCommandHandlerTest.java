package com.discordia.user.application.command.deleteavatar;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.discordia.user.application.port.out.AvatarCleanupPort;
import com.discordia.user.application.service.AvatarProfileAccess;
import com.discordia.user.application.service.avatar.AvatarThumbnailInvalidator;
import com.discordia.user.domain.exception.*;
import com.discordia.user.domain.model.valueObject.Username;
import com.discordia.user.domain.port.out.*;
import org.junit.jupiter.api.Test;

class DeleteAvatarCommandHandlerTest {
  @Test
  void rejectsForeignAndInactiveOwnersBeforePersistence() {
    var uploads = mock(AvatarUploadRepositoryPort.class);
    var settings = mock(AvatarSettingsRepositoryPort.class);
    var cleanup = mock(AvatarCleanupPort.class);
    var access = mock(AvatarProfileAccess.class);
    var thumbnails = mock(AvatarThumbnailInvalidator.class);
    var handler =
        new DeleteAvatarCommandHandlerImpl(
            access,
            uploads,
            settings,
            cleanup,
            thumbnails,
            java.time.Clock.fixed(
                com.discordia.user.AvatarTestFixtures.NOW, java.time.ZoneOffset.UTC));
    assertThatThrownBy(
            () -> handler.handle(new DeleteAvatarCommand("testuser", new Username("otheruser"))))
        .isInstanceOf(UserAccessDeniedException.class);
    verifyNoInteractions(uploads, settings, cleanup, access, thumbnails);
    assertThatThrownBy(
            () -> handler.handle(new DeleteAvatarCommand("testuser", new Username("testuser"))))
        .isInstanceOf(ProfileNotFoundException.class);
    verifyNoInteractions(settings, cleanup, access, thumbnails);
  }
}
