package com.discordia.user.application.command.registeravatarupload;

import static com.discordia.user.AvatarTestFixtures.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.discordia.user.application.exception.SignedUrlUnavailableException;
import com.discordia.user.application.port.out.*;
import com.discordia.user.application.result.SignedUploadUrl;
import com.discordia.user.domain.exception.ProfileNotFoundException;
import com.discordia.user.domain.model.*;
import com.discordia.user.domain.model.valueObject.AvatarCrop;
import com.discordia.user.domain.model.valueObject.AvatarUploadStatus;
import com.discordia.user.domain.policy.AvatarUploadPolicy;
import com.discordia.user.domain.port.out.AvatarUploadRepositoryPort;
import com.discordia.user.domain.port.out.UserProfileRepositoryPort;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class RegisterAvatarUploadCommandHandlerTest {
  private final AvatarUploadRepositoryPort uploads = mock(AvatarUploadRepositoryPort.class);
  private final UserProfileRepositoryPort profiles = mock(UserProfileRepositoryPort.class);
  private final RegisterAvatarUploadCommandHandler handler =
      new RegisterAvatarUploadCommandHandlerImpl(
          uploads,
          profiles,
          new AvatarUploadPolicy(Duration.ofHours(24)),
          Clock.fixed(NOW, ZoneOffset.UTC));

  @Test
  void registersAnIndependentAttemptUnderOwnerLock() {
    var attempt = upload(1);
    when(uploads.lockOwner(attempt.owner())).thenReturn(true);
    when(profiles.findProfileWithoutLogicalDeletionByOwnerUsername(attempt.owner()))
        .thenReturn(Optional.of(mock(UserProfile.class)));
    when(uploads.nextRequestSequence(attempt.owner())).thenReturn(2L);
    var crop = new AvatarCrop(100000, 100000, 5000, 5000, 10000);
    var original = command(attempt, NOW.plusSeconds(300));
    handler.handle(
        new RegisterAvatarUploadCommand(
            original.owner(), original.contentType(), original.signedUrl(), crop));
    var capture = ArgumentCaptor.forClass(AvatarUpload.class);
    var order = inOrder(uploads);
    order.verify(uploads).lockOwner(attempt.owner());
    order.verify(uploads).nextRequestSequence(attempt.owner());
    order.verify(uploads).save(capture.capture());
    assertThat(capture.getValue().status()).isEqualTo(AvatarUploadStatus.UNCONFIRMED);
    assertThat(capture.getValue().crop()).isEqualTo(crop);
    assertThat(capture.getValue().requestSequence()).isEqualTo(2);
    assertThat(capture.getValue().confirmationDeadline()).isEqualTo(NOW.plusSeconds(86700));
  }

  @Test
  void rejectsMissingProfileAndAlreadyExpiredUrl() {
    var attempt = upload(1);
    when(uploads.lockOwner(attempt.owner())).thenReturn(true);
    assertThatThrownBy(() -> handler.handle(command(attempt, NOW.plusSeconds(300))))
        .isInstanceOf(ProfileNotFoundException.class);
    when(profiles.findProfileWithoutLogicalDeletionByOwnerUsername(attempt.owner()))
        .thenReturn(Optional.of(mock(UserProfile.class)));
    assertThatThrownBy(() -> handler.handle(command(attempt, NOW)))
        .isInstanceOf(SignedUrlUnavailableException.class);
    verify(uploads, never()).save(any());
  }

  private RegisterAvatarUploadCommand command(AvatarUpload attempt, Instant expiration) {
    return new RegisterAvatarUploadCommand(
        attempt.owner(),
        attempt.contentType(),
        new SignedUploadUrl(
            attempt.uploadId(),
            "https://storage.googleapis.com/object",
            expiration,
            Map.of(),
            attempt.pendingBucket(),
            attempt.pendingObject()));
  }
}
