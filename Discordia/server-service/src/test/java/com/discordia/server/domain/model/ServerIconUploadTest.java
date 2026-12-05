package com.discordia.server.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.discordia.server.domain.exception.icon.ServerIconImageFormatInvalidException;
import com.discordia.server.domain.exception.icon.ServerIconImageTooLargeException;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ServerIconUploadTest {

  private static final Instant NOW = Instant.parse("2026-11-21T12:00:00Z");
  private static final IconCrop CROP = new IconCrop(100, 100, null, null, null);

  @Test
  void validatesTheDeclaredFile() {
    assertThatThrownBy(() -> new ServerIconUploadRequest("image/gif", 10))
        .isInstanceOf(ServerIconImageFormatInvalidException.class);
    assertThatThrownBy(() -> new ServerIconUploadRequest("image/png", 0))
        .isInstanceOf(ServerIconImageFormatInvalidException.class);
    assertThatThrownBy(() -> new ServerIconUploadRequest(null, 10))
        .isInstanceOf(ServerIconImageFormatInvalidException.class);
    assertThatThrownBy(
            () ->
                new ServerIconUploadRequest(
                    "image/png", ServerIconUploadRequest.MAX_SIZE_BYTES + 1))
        .isInstanceOf(ServerIconImageTooLargeException.class);
  }

  @Test
  void startsPendingWithItsCropAndNormalizedCreator() {
    var upload = pending(NOW);

    assertThat(upload.isPending()).isTrue();
    assertThat(upload.isCurrent()).isFalse();
    assertThat(upload.createdBy()).isEqualTo("mateo");
    assertThat(upload.crop()).isEqualTo(CROP);
    assertThat(upload.thumbnailState()).isEqualTo(ServerIconThumbnailState.PENDING);
  }

  @Test
  void anApprovedAndSelectedUploadIsTheCurrentIcon() {
    var upload = pending(NOW).approveAndSelect("server-icons/x", "image/webp", 20);

    assertThat(upload.isCurrent()).isTrue();
    assertThat(upload.imageObject()).isEqualTo("server-icons/x");
    assertThat(upload.contentType()).isEqualTo("image/webp");
    assertThat(upload.sizeBytes()).isEqualTo(20);
  }

  @Test
  void anOutdatedApprovalKeepsTheObjectButIsNotShown() {
    var upload = pending(NOW).approveOutdated("server-icons/x", "image/png", 10);

    assertThat(upload.status()).isEqualTo(ServerIconStatus.DISCARDED);
    assertThat(upload.isCurrent()).isFalse();
    assertThat(upload.imageObject()).isEqualTo("server-icons/x");
  }

  @Test
  void terminalStatesLeaveTheIconUnselected() {
    var current = pending(NOW).approveAndSelect("server-icons/x", "image/png", 10);

    assertThat(current.discard().status()).isEqualTo(ServerIconStatus.DISCARDED);
    assertThat(current.discard().selected()).isFalse();
    assertThat(current.discard().imageObject()).isEqualTo("server-icons/x");
    assertThat(pending(NOW).expire().status()).isEqualTo(ServerIconStatus.EXPIRED);
    assertThat(pending(NOW).cancel().status()).isEqualTo(ServerIconStatus.CANCELLED);
  }

  @Test
  void aRejectionKeepsATrimmedReasonWithAFallback() {
    assertThat(pending(NOW).reject("  INVALID_IMAGE  ").rejectionReason())
        .isEqualTo("INVALID_IMAGE");
    assertThat(pending(NOW).reject(" ").rejectionReason()).isEqualTo("REJECTED");
    assertThat(pending(NOW).reject("x".repeat(300)).rejectionReason()).hasSize(200);
  }

  @Test
  void recordsTheThumbnailResultAndTheNewCrop() {
    var current = pending(NOW).approveAndSelect("server-icons/x", "image/png", 10);
    var nextCrop = new IconCrop(100, 100, 5000, 5000, 5000);

    assertThat(current.withThumbnail(true, "thumbnails/x.webp").hasThumbnail()).isTrue();
    assertThat(current.withThumbnail(false, "ignored").thumbnailObject()).isNull();
    assertThat(current.withThumbnail(false, null).thumbnailState())
        .isEqualTo(ServerIconThumbnailState.FAILED);
    assertThat(current.hasThumbnail()).isFalse();
    assertThat(current.withCrop(nextCrop).crop()).isEqualTo(nextCrop);
  }

  @Test
  void theLaterRequestWinsAndTheIdBreaksTies() {
    var older = pending(NOW);
    var newer = pending(NOW.plusSeconds(1));

    assertThat(newer.isNewerThan(older)).isTrue();
    assertThat(older.isNewerThan(newer)).isFalse();

    var a = withId(new UUID(0, 1));
    var b = withId(new UUID(0, 2));
    assertThat(b.isNewerThan(a)).isTrue();
    assertThat(a.isNewerThan(b)).isFalse();
  }

  private static ServerIconUpload withId(UUID id) {
    return ServerIconUpload.pending(
        id,
        UUID.randomUUID(),
        new ServerIconUploadRequest("image/png", 10),
        CROP,
        "mateo",
        NOW,
        NOW.plusSeconds(600));
  }

  static ServerIconUpload pending(Instant createdAt) {
    return ServerIconUpload.pending(
        UUID.randomUUID(),
        UUID.randomUUID(),
        new ServerIconUploadRequest("image/png", 10),
        CROP,
        " Mateo ",
        createdAt,
        createdAt.plusSeconds(600));
  }
}
