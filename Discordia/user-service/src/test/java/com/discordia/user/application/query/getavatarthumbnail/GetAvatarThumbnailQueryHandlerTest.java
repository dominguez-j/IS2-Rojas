package com.discordia.user.application.query.getavatarthumbnail;

import static com.discordia.user.AvatarTestFixtures.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.discordia.user.application.port.out.AvatarThumbnailFeature;
import com.discordia.user.application.port.out.SignedUrlProvider;
import com.discordia.user.application.result.SignedDownloadUrl;
import com.discordia.user.application.service.AvatarProfileAccess;
import com.discordia.user.domain.model.*;
import com.discordia.user.domain.model.valueObject.*;
import com.discordia.user.domain.port.out.*;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class GetAvatarThumbnailQueryHandlerTest {
  private final AvatarUploadRepositoryPort uploads = mock(AvatarUploadRepositoryPort.class);
  private final AvatarSettingsRepositoryPort settings = mock(AvatarSettingsRepositoryPort.class);
  private final AvatarThumbnailRepositoryPort thumbnails =
      mock(AvatarThumbnailRepositoryPort.class);
  private final SignedUrlProvider signer = mock(SignedUrlProvider.class);
  private final AvatarProfileAccess access = mock(AvatarProfileAccess.class);
  private final Username owner = new Username("testuser");
  private final GetAvatarThumbnailQueryHandler handler =
      new GetAvatarThumbnailQueryHandlerImpl(
          access,
          uploads,
          settings,
          thumbnails,
          signer,
          new AvatarColor("#112233"),
          AvatarThumbnailFeature.ENABLED);

  @Test
  void usesDefaultOrChosenColorWithoutMetadataWhenNoCurrentAvatarExists() {
    var result = handler.handle(new GetAvatarThumbnailQuery("testuser", owner));
    assertThat(result.uploadId()).isNull();
    assertThat(result.url()).isNull();
    assertThat(result.crop()).isNull();
    assertThat(result.fallbackColor()).isEqualTo("#112233");

    when(settings.findByOwner(owner))
        .thenReturn(Optional.of(new AvatarSettings(owner, new AvatarColor("#abcdef"), 0)));
    assertThat(handler.handle(new GetAvatarThumbnailQuery("testuser", owner)).fallbackColor())
        .isEqualTo("#ABCDEF");
    verifyNoInteractions(signer);
  }

  @Test
  void returnsAvatarMetadataAndNoUrlWhenThumbnailIsNotYetAvailable() {
    var current = currentAvatar();
    when(uploads.findCurrent(owner)).thenReturn(Optional.of(current));
    when(thumbnails.findById(current.uploadId())).thenReturn(Optional.empty());

    var result = handler.handle(new GetAvatarThumbnailQuery("testuser", owner));

    assertThat(result.uploadId()).isEqualTo(current.uploadId());
    assertThat(result.crop()).isEqualTo(current.crop());
    assertThat(result.url()).isNull();
    assertThat(result.expiresAt()).isNull();
    assertThat(result.width()).isNull();
    assertThat(result.height()).isNull();
    assertThat(result.fallbackColor()).isEqualTo("#112233");
    verifyNoInteractions(signer);
  }

  @Test
  void signsOnlyAnAvailableThumbnailForTheCurrentValidAvatar() {
    var current = currentAvatar();
    var thumbnail = availableThumbnail(current);
    when(uploads.findCurrent(owner)).thenReturn(Optional.of(current));
    when(thumbnails.findById(current.uploadId())).thenReturn(Optional.of(thumbnail));
    when(signer.createAvatarThumbnailDownloadUrl(thumbnail.output()))
        .thenReturn(new SignedDownloadUrl("https://thumbnail", NOW.plusSeconds(300)));

    var result = handler.handle(new GetAvatarThumbnailQuery("testuser", owner));

    assertThat(result.uploadId()).isEqualTo(current.uploadId());
    assertThat(result.url()).isEqualTo("https://thumbnail");
    assertThat(result.expiresAt()).isEqualTo(NOW.plusSeconds(300));
    assertThat(result.width()).isEqualTo(192);
    assertThat(result.height()).isEqualTo(256);
    assertThat(result.crop()).isEqualTo(current.crop());
  }

  @Test
  void doesNotReadOrSignThumbnailsWhenTheFeatureIsDisabled() {
    var current = currentAvatar();
    when(uploads.findCurrent(owner)).thenReturn(Optional.of(current));
    var disabled =
        new GetAvatarThumbnailQueryHandlerImpl(
            access,
            uploads,
            settings,
            thumbnails,
            signer,
            new AvatarColor("#112233"),
            AvatarThumbnailFeature.DISABLED);

    var result = disabled.handle(new GetAvatarThumbnailQuery("testuser", owner));

    assertThat(result.uploadId()).isEqualTo(current.uploadId());
    assertThat(result.crop()).isEqualTo(current.crop());
    assertThat(result.url()).isNull();
    assertThat(result.expiresAt()).isNull();
    assertThat(result.width()).isNull();
    assertThat(result.height()).isNull();
    assertThat(result.fallbackColor()).isEqualTo("#112233");
    verifyNoInteractions(thumbnails, signer);
  }

  @Test
  void neverSignsFailedOrInvalidatedThumbnails() {
    var current = currentAvatar();
    when(uploads.findCurrent(owner)).thenReturn(Optional.of(current));
    when(thumbnails.findById(current.uploadId()))
        .thenReturn(Optional.of(failedThumbnail(current).invalidate(NOW)));

    var result = handler.handle(new GetAvatarThumbnailQuery("testuser", owner));

    assertThat(result.url()).isNull();
    assertThat(result.width()).isNull();
    assertThat(result.fallbackColor()).isEqualTo("#112233");
    verifyNoInteractions(signer);
  }

  private AvatarUpload currentAvatar() {
    var attempt = upload(1).withCrop(new AvatarCrop(1920, 1080, 5000, 5000, 8000));
    return attempt.applyImageValidationResult(approved(attempt), true);
  }
}
