package com.discordia.bis.application.model.valueObject;

import com.discordia.bis.domain.model.valueObject.ObjectVersion;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Objects;

/** Immutable metadata of a finalized attachment object. */
public record MessageUploadFinalization(ObjectVersion object, long sizeBytes, Instant createdAt) {
  public static final long MAX_BYTES = 30_000_000;

  public MessageUploadFinalization {
    Objects.requireNonNull(object);
    if (sizeBytes < 1 || sizeBytes > MAX_BYTES) {
      throw new IllegalArgumentException("Attachment object size is outside the upload limits");
    }
    createdAt = Objects.requireNonNull(createdAt).truncatedTo(ChronoUnit.MICROS);
  }
}
