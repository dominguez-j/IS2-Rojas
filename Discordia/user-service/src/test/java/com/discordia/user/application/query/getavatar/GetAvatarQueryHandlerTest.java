package com.discordia.user.application.query.getavatar;

import static com.discordia.user.AvatarTestFixtures.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.discordia.user.application.port.out.SignedUrlProvider;
import com.discordia.user.application.result.SignedDownloadUrl;
import com.discordia.user.application.service.AvatarProfileAccess;
import com.discordia.user.domain.model.*;
import com.discordia.user.domain.model.valueObject.*;
import com.discordia.user.domain.port.out.*;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class GetAvatarQueryHandlerTest {
  private final AvatarUploadRepositoryPort uploads = mock(AvatarUploadRepositoryPort.class);
  private final AvatarSettingsRepositoryPort settings = mock(AvatarSettingsRepositoryPort.class);
  private final SignedUrlProvider signer = mock(SignedUrlProvider.class);
  private final AvatarProfileAccess access = mock(AvatarProfileAccess.class);
  private final Username owner = new Username("testuser");
  private final GetAvatarQueryHandler handler =
      new GetAvatarQueryHandlerImpl(access, uploads, settings, signer, new AvatarColor("#112233"));

  @Test
  void usesDefaultOrChosenColorWithoutSigningWhenNoCurrentImageExists() {
    assertThat(handler.handle(new GetAvatarQuery("TESTUSER", owner)).fallbackColor())
        .isEqualTo("#112233");
    when(settings.findByOwner(owner))
        .thenReturn(Optional.of(new AvatarSettings(owner, new AvatarColor("#abcdef"), 0)));
    var result = handler.handle(new GetAvatarQuery("testuser", owner));
    assertThat(result.fallbackColor()).isEqualTo("#ABCDEF");
    assertThat(result.url()).isNull();
    verifyNoInteractions(signer);
  }

  @Test
  void signsThePersistedApprovedReferenceAndDefaultsUnsetColor() {
    var attempt = upload(1).withCrop(new AvatarCrop(1920, 1080, 5000, 5000, 8000));
    var current = attempt.applyImageValidationResult(approved(attempt), true);
    when(uploads.findCurrent(owner)).thenReturn(Optional.of(current));
    when(settings.findByOwner(owner)).thenReturn(Optional.of(new AvatarSettings(owner, null, 0)));
    when(signer.createAvatarDownloadUrl(current.validation().target()))
        .thenReturn(new SignedDownloadUrl("https://image", NOW.plusSeconds(300)));
    var result = handler.handle(new GetAvatarQuery("testuser", owner));
    assertThat(result.uploadId()).isEqualTo(attempt.uploadId());
    assertThat(result.crop()).isEqualTo(attempt.crop());
    assertThat(result.fallbackColor()).isEqualTo("#112233");
    assertThat(result.expiresAt()).isEqualTo(NOW.plusSeconds(300));
  }
}
