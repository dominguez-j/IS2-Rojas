package com.discordia.bis.application.usecase.avatarUrl.signAvatarDownload;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.discordia.bis.application.exception.InvalidAvatarUrlRequest;
import com.discordia.bis.application.port.out.AvatarDownloadSigner;
import com.discordia.bis.application.result.AvatarDownloadGrant;
import com.discordia.bis.domain.model.valueObject.UploadKind;
import java.net.URI;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class SignAvatarDownloadUseCaseTest {
  private final AvatarDownloadSigner signer = mock(AvatarDownloadSigner.class);
  private final SignAvatarDownloadUseCase useCase = new SignAvatarDownloadUseCase(signer);

  @Test
  void signsTheExactApprovedGeneration() {
    var object = UploadKind.AVATAR.validatedObject(UUID.randomUUID());
    var grant = new AvatarDownloadGrant(URI.create("https://example.test"), Instant.now());
    when(signer.sign(object, 123)).thenReturn(grant);

    assertThat(useCase.handle(object, "123")).isEqualTo(grant);
    verify(signer).sign(object, 123);
  }

  @Test
  void rejectsAnotherFamilyWithoutCallingTheSigner() {
    assertThatThrownBy(
            () -> useCase.handle(UploadKind.AVATAR.pendingObject(UUID.randomUUID()), "123"))
        .isInstanceOf(InvalidAvatarUrlRequest.class);
    verifyNoInteractions(signer);
  }
}
