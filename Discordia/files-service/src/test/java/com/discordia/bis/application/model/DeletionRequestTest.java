package com.discordia.bis.application.model;

import static org.assertj.core.api.Assertions.*;

import com.discordia.bis.application.exception.InvalidDeletionRequest;
import com.discordia.bis.application.model.valueObject.*;
import com.discordia.bis.domain.model.valueObject.UploadKind;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.Test;

class DeletionRequestTest {
  private DeletionRequest request() {
    return new DeletionRequest(
        UUID.randomUUID(),
        UUID.randomUUID(),
        1,
        UUID.randomUUID(),
        "REMOVED",
        Instant.parse("2026-10-10T12:00:00.123456789Z"),
        UploadKind.AVATAR);
  }

  @Test
  void identifiesAnUploadWithoutKnowingAnyStorageVersion() {
    var request = request();
    assertThat(request.notBefore()).isEqualTo(Instant.parse("2026-10-10T12:00:00.123456Z"));
    assertThat(request.toBuilder().eventId(UUID.randomUUID()).build().identity())
        .isEqualTo(request.identity());
    assertThat(request.toBuilder().requestNo(2).build().identity())
        .isNotEqualTo(request.identity());
  }

  @Test
  void rejectsInvalidIdentityAndRequestNumbers() {
    assertThatThrownBy(() -> request().toBuilder().requestNo(0).build())
        .isInstanceOf(InvalidDeletionRequest.class);
    assertThatThrownBy(() -> request().toBuilder().uploadId(null).build())
        .isInstanceOf(InvalidDeletionRequest.class);
    assertThatThrownBy(() -> request().toBuilder().reason(" ").build())
        .isInstanceOf(InvalidDeletionRequest.class);
  }

  @Test
  void familyRejectsLocationsOfAnotherUploadAndKeepsAnImmutableSnapshot() {
    var request = request();
    var locations =
        new ArrayList<>(List.of(new ObjectLocation("bucket", "pending/" + request.uploadId())));
    var work =
        new DeletionWork(request.deletionId(), request.uploadId(), UploadKind.AVATAR, locations);
    locations.clear();
    assertThat(work.locations()).hasSize(1);
    assertThatThrownBy(() -> work.locations().clear())
        .isInstanceOf(UnsupportedOperationException.class);
    assertThatThrownBy(
            () ->
                new DeletionWork(
                    request.deletionId(),
                    request.uploadId(),
                    UploadKind.AVATAR,
                    List.of(new ObjectLocation("bucket", "pending/" + UUID.randomUUID()))))
        .isInstanceOf(InvalidDeletionRequest.class);
  }

  @Test
  void kindIsRequiredAndOnlyNonAvatarKindsChangeTheStoredIdentity() {
    var avatar = request();
    assertThat(avatar.identity()).startsWith(avatar.deletionId().toString());
    var emoji = avatar.toBuilder().kind(UploadKind.EMOJI).build();
    assertThat(emoji.identity()).isEqualTo("EMOJI:" + avatar.identity());
    assertThatThrownBy(() -> avatar.toBuilder().kind(null).build())
        .isInstanceOf(InvalidDeletionRequest.class);
  }

  @Test
  void emojiFamilyAdmitsOnlyEmojiKeysAndHasNoThumbnail() {
    var request = request();
    var id = request.uploadId();
    var pending = new ObjectLocation("pending-bucket", "pending/emojis/" + id);
    var approved = new ObjectLocation("validated-bucket", "emojis/" + id);
    var work =
        new DeletionWork(request.deletionId(), id, UploadKind.EMOJI, List.of(pending, approved));
    assertThat(work.pendingObject()).isEqualTo("pending/emojis/" + id);
    assertThat(work.requiresProvenance(approved)).isTrue();
    assertThat(work.requiresProvenance(pending)).isFalse();
    for (var foreign :
        List.of(
            new ObjectLocation("pending-bucket", "pending/" + id),
            new ObjectLocation("validated-bucket", "avatars/" + id),
            new ObjectLocation("validated-bucket", "thumbnails/" + id + ".webp")))
      assertThatThrownBy(
              () -> new DeletionWork(request.deletionId(), id, UploadKind.EMOJI, List.of(foreign)))
          .isInstanceOf(InvalidDeletionRequest.class);
  }
}
