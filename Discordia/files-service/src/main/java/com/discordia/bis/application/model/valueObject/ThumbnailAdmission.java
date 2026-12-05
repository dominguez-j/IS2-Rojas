package com.discordia.bis.application.model.valueObject;

import com.discordia.bis.application.exception.InvalidThumbnail;
import com.discordia.bis.domain.model.valueObject.ObjectVersion;
import java.util.Optional;
import java.util.UUID;

/** Fuentes exactas compartidas por aprobación y recuperación; no ejecuta integraciones. */
public record ThumbnailAdmission(
    UUID uploadId, ObjectVersion original, ObjectVersion source, boolean animated) {
  public ThumbnailAdmission {
    if (uploadId == null || original == null || source == null) throw new InvalidThumbnail();
  }

  public ThumbnailJob createJob(ThumbnailRecipe recipe) {
    return new ThumbnailJob(
        uploadId,
        UUID.randomUUID(),
        original,
        source,
        animated,
        recipe,
        ThumbnailState.PENDING,
        Optional.empty(),
        Optional.empty(),
        Optional.empty());
  }

  public boolean matches(ThumbnailJob job) {
    return uploadId.equals(job.uploadId())
        && original.equals(job.original())
        && source.equals(job.source());
  }

  public boolean belongsTo(UploadControl control, String pendingBucket, String validatedBucket) {
    return uploadId.equals(control.uploadId())
        && !control.cancelled()
        && original.bucket().equals(pendingBucket)
        && source.bucket().equals(validatedBucket)
        && original.bucket().equals(control.sourceBucket())
        && original.object().equals(control.sourceObject())
        && Long.valueOf(original.generation()).equals(control.sourceGeneration());
  }
}
