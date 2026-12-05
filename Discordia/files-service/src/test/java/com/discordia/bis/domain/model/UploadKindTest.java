package com.discordia.bis.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.discordia.bis.domain.exception.InvalidImageApproval;
import com.discordia.bis.domain.exception.InvalidImageUpload;
import com.discordia.bis.domain.model.valueObject.ImageFormat;
import com.discordia.bis.domain.model.valueObject.ObjectVersion;
import com.discordia.bis.domain.model.valueObject.UploadKind;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class UploadKindTest {
  private final UUID id = UUID.fromString("9c7a6b5d-4936-4a28-9e39-0519a6d2b42a");

  @Test
  void recognizesEachFlowByItsExactPendingName() {
    assertThat(UploadKind.ofPendingObject("pending/" + id)).contains(UploadKind.AVATAR);
    assertThat(UploadKind.ofPendingObject("pending/emojis/" + id)).contains(UploadKind.EMOJI);
    assertThat(UploadKind.ofPendingObject("pending/server-icons/" + id))
        .contains(UploadKind.SERVER_ICON);
    assertThat(UploadKind.ofPendingObject("pending/server-icons/" + id + "/x")).isEmpty();
    assertThat(UploadKind.ofPendingObject("pending/emojis/" + id + "/x")).isEmpty();
    assertThat(UploadKind.ofPendingObject("pending/otros/" + id)).isEmpty();
    assertThat(UploadKind.ofPendingObject("emojis/" + id)).isEmpty();
    assertThat(UploadKind.ofPendingObject(null)).isEmpty();
  }

  @Test
  void keepsAvatarsAndEmojisInSeparateLocations() {
    var avatar = new ImageUpload(id, new ObjectVersion("pending", "pending/" + id, 1));
    var emoji = new ImageUpload(id, new ObjectVersion("pending", "pending/emojis/" + id, 1));

    assertThat(avatar.kind()).isEqualTo(UploadKind.AVATAR);
    assertThat(avatar.destinationObject()).isEqualTo("avatars/" + id);
    assertThat(emoji.kind()).isEqualTo(UploadKind.EMOJI);
    assertThat(emoji.destinationObject()).isEqualTo("emojis/" + id);
    var icon = new ImageUpload(id, new ObjectVersion("pending", "pending/server-icons/" + id, 1));
    assertThat(icon.kind()).isEqualTo(UploadKind.SERVER_ICON);
    assertThat(icon.destinationObject()).isEqualTo("server-icons/" + id);
    assertThatThrownBy(
            () ->
                new ImageUpload(
                    UUID.randomUUID(), new ObjectVersion("p", "pending/emojis/" + id, 1)))
        .isInstanceOf(InvalidImageUpload.class);
  }

  @Test
  void appliesTheFormatsAndSizeOfEachKind() {
    assertThat(UploadKind.AVATAR.accepts(ImageFormat.GIF)).isFalse();
    assertThat(UploadKind.AVATAR.accepts(ImageFormat.JPEG)).isTrue();
    assertThat(UploadKind.EMOJI.accepts(ImageFormat.GIF)).isTrue();
    assertThat(UploadKind.EMOJI.accepts(ImageFormat.JPEG)).isFalse();
    assertThat(UploadKind.SERVER_ICON.accepts(ImageFormat.JPEG)).isTrue();
    assertThat(UploadKind.SERVER_ICON.accepts(ImageFormat.GIF)).isFalse();
    assertThat(UploadKind.SERVER_ICON.acceptsSize(5_000_000)).isTrue();
    assertThat(UploadKind.SERVER_ICON.acceptsSize(5_000_001)).isFalse();
    assertThat(UploadKind.AVATAR.acceptsSize(5_000_001)).isFalse();
    assertThat(UploadKind.EMOJI.acceptsSize(5L * 1024 * 1024)).isTrue();
    assertThat(UploadKind.EMOJI.acceptsSize(5L * 1024 * 1024 + 1)).isFalse();
    assertThat(UploadKind.largestMaxBytes()).isEqualTo(5L * 1024 * 1024);
  }

  @Test
  void approvesOnlyWhatTheKindAccepts() {
    assertThat(ImageValidation.approved(UploadKind.EMOJI, "image/gif", 10, true).isAnimated())
        .isTrue();
    assertThatThrownBy(() -> ImageValidation.approved(UploadKind.AVATAR, "image/gif", 10))
        .isInstanceOf(InvalidImageApproval.class);
    assertThatThrownBy(() -> ImageValidation.approved(UploadKind.EMOJI, "image/jpeg", 10))
        .isInstanceOf(InvalidImageApproval.class);
  }

  @Test
  void avatarsAndServerIconsGenerateThumbnails() {
    assertThat(UploadKind.AVATAR.hasThumbnail()).isTrue();
    assertThat(UploadKind.SERVER_ICON.hasThumbnail()).isTrue();
    assertThat(UploadKind.EMOJI.hasThumbnail()).isFalse();
  }
}
