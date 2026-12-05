package com.discordia.bis.application.policy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.discordia.bis.application.exception.InvalidAvatarUrlRequest;
import com.discordia.bis.application.model.valueObject.ThumbnailJob;
import com.discordia.bis.domain.model.valueObject.UploadKind;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

class AvatarUrlPolicyTest {
  private static final UUID ID = UUID.randomUUID();
  private static final String ORIGINAL = UploadKind.AVATAR.validatedObject(ID);
  private static final String THUMBNAIL = ThumbnailJob.destinationObject(ID);

  @Test
  void acceptsTheOriginalAndReturnsItsGeneration() {
    assertThat(AvatarUrlPolicy.requireOriginal(ORIGINAL, "123")).isEqualTo(123);
  }

  @Test
  void acceptsTheThumbnailAndReturnsItsGeneration() {
    assertThat(AvatarUrlPolicy.requireThumbnail(THUMBNAIL, "456")).isEqualTo(456);
  }

  @Test
  void rejectsOtherFamiliesAndMalformedKeys() {
    assertThatThrownBy(
            () -> AvatarUrlPolicy.requireOriginal(UploadKind.AVATAR.pendingObject(ID), "1"))
        .isInstanceOf(InvalidAvatarUrlRequest.class);
    assertThatThrownBy(() -> AvatarUrlPolicy.requireOriginal(THUMBNAIL, "1"))
        .isInstanceOf(InvalidAvatarUrlRequest.class);
    assertThatThrownBy(() -> AvatarUrlPolicy.requireThumbnail(ORIGINAL, "1"))
        .isInstanceOf(InvalidAvatarUrlRequest.class);
    assertThatThrownBy(() -> AvatarUrlPolicy.requireThumbnail("thumbnails/other.webp", "1"))
        .isInstanceOf(InvalidAvatarUrlRequest.class);
    assertThatThrownBy(() -> AvatarUrlPolicy.requireOriginal(null, "1"))
        .isInstanceOf(InvalidAvatarUrlRequest.class);
  }

  @ParameterizedTest
  @NullSource
  @ValueSource(strings = {"0", "-1", "abc", "9223372036854775808"})
  void rejectsInvalidGenerations(String generation) {
    assertThatThrownBy(() -> AvatarUrlPolicy.requireOriginal(ORIGINAL, generation))
        .isInstanceOf(InvalidAvatarUrlRequest.class);
    assertThatThrownBy(() -> AvatarUrlPolicy.requireThumbnail(THUMBNAIL, generation))
        .isInstanceOf(InvalidAvatarUrlRequest.class);
  }
}
