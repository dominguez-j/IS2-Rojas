package com.discordia.bis.application.usecase.avatarUrl.signThumbnailDownload;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.discordia.bis.application.exception.InvalidAvatarUrlRequest;
import com.discordia.bis.application.model.valueObject.ThumbnailJob;
import com.discordia.bis.application.port.out.AvatarDownloadSigner;
import com.discordia.bis.application.result.AvatarDownloadGrant;
import com.discordia.bis.domain.model.valueObject.UploadKind;
import java.net.URI;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class SignAvatarThumbnailDownloadUseCaseTest {
  private final AvatarDownloadSigner signer = mock(AvatarDownloadSigner.class);
  private final SignAvatarThumbnailDownloadUseCase useCase =
      new SignAvatarThumbnailDownloadUseCase(signer);

  @Test
  void signsTheExactAvailableThumbnailGeneration() {
    var object = ThumbnailJob.destinationObject(UUID.randomUUID());
    var grant = new AvatarDownloadGrant(URI.create("https://example.test"), Instant.now());
    when(signer.sign(object, 456)).thenReturn(grant);

    assertThat(useCase.handle(object, "456")).isEqualTo(grant);
    verify(signer).sign(object, 456);
  }

  @Test
  void rejectsTheOriginalWithoutCallingTheSigner() {
    assertThatThrownBy(
            () -> useCase.handle(UploadKind.AVATAR.validatedObject(UUID.randomUUID()), "456"))
        .isInstanceOf(InvalidAvatarUrlRequest.class);
    verifyNoInteractions(signer);
  }
}
