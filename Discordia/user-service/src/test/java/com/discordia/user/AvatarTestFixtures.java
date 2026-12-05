package com.discordia.user;

import com.discordia.user.domain.model.*;
import com.discordia.user.domain.model.valueObject.*;
import java.time.Instant;
import java.util.UUID;

public final class AvatarTestFixtures {
  public static final Instant NOW = Instant.parse("2026-10-03T12:00:00Z");

  private AvatarTestFixtures() {}

  public static AvatarUpload upload(long sequence) {
    return upload(UUID.randomUUID(), sequence);
  }

  public static AvatarUpload upload(UUID id, long sequence) {
    return new AvatarUpload(
        id,
        new Username("testuser"),
        sequence,
        new AvatarContentType("image/png"),
        "discordia-test-pending",
        "pending/" + id,
        NOW,
        NOW.plusSeconds(300),
        NOW.plusSeconds(86700),
        AvatarUploadStatus.UNCONFIRMED,
        null,
        null);
  }

  public static AvatarValidation approved(AvatarUpload upload) {
    return new AvatarValidation(
        true,
        new AvatarObject(upload.pendingBucket(), upload.pendingObject(), 10),
        new AvatarObject("discordia-test-validated", "avatars/" + upload.uploadId(), 20),
        new AvatarContentType("image/png"),
        100L,
        NOW.plusSeconds(1),
        NOW.plusSeconds(2),
        null);
  }

  public static AvatarValidation rejected(AvatarUpload upload) {
    return new AvatarValidation(
        false,
        new AvatarObject(upload.pendingBucket(), upload.pendingObject(), 10),
        null,
        null,
        null,
        NOW.plusSeconds(1),
        NOW.plusSeconds(2),
        "INVALID_IMAGE");
  }

  public static AvatarThumbnail availableThumbnail(AvatarUpload upload) {
    return AvatarThumbnail.available(
        upload.uploadId(),
        new AvatarObject(
            "discordia-test-validated", "thumbnails/" + upload.uploadId() + ".webp", 30),
        new AvatarContentType("image/webp"),
        3844L,
        192,
        256,
        NOW.plusSeconds(3));
  }

  public static AvatarThumbnail failedThumbnail(AvatarUpload upload) {
    return AvatarThumbnail.failed(upload.uploadId(), "INVALID_OUTPUT", NOW.plusSeconds(3));
  }
}
