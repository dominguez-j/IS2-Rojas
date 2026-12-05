package com.discordia.user.application.command.expireavatarupload;

import static com.discordia.user.AvatarTestFixtures.*;
import static org.mockito.Mockito.*;

import com.discordia.user.application.service.avatar.AvatarThumbnailInvalidator;
import com.discordia.user.domain.port.out.AvatarUploadRepositoryPort;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;

class ExpireAvatarUploadCommandHandlerTest {
  @Test
  void expiresOnlyDueUnconfirmedAttempts() {
    var uploads = mock(AvatarUploadRepositoryPort.class);
    var attempt = upload(1);
    when(uploads.findOwner(attempt.uploadId())).thenReturn(Optional.of(attempt.owner()));
    when(uploads.findById(attempt.uploadId())).thenReturn(Optional.of(attempt));
    var thumbnails = mock(AvatarThumbnailInvalidator.class);
    var early =
        new ExpireAvatarUploadCommandHandlerImpl(
            uploads,
            Clock.fixed(NOW, ZoneOffset.UTC),
            mock(com.discordia.user.application.port.out.AvatarCleanupPort.class),
            thumbnails);
    early.handle(new ExpireAvatarUploadCommand(attempt.uploadId()));
    verify(uploads, never()).save(any());
    var due =
        new ExpireAvatarUploadCommandHandlerImpl(
            uploads,
            Clock.fixed(attempt.confirmationDeadline(), ZoneOffset.UTC),
            mock(com.discordia.user.application.port.out.AvatarCleanupPort.class),
            thumbnails);
    due.handle(new ExpireAvatarUploadCommand(attempt.uploadId()));
    verify(uploads).save(attempt.expireIfUnconfirmed(attempt.confirmationDeadline()));
    due.handle(new ExpireAvatarUploadCommand(UUID.randomUUID()));
  }
}
