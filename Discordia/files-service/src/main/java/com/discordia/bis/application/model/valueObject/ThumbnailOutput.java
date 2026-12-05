package com.discordia.bis.application.model.valueObject;

import com.discordia.bis.application.exception.InvalidThumbnail;
import com.discordia.bis.domain.model.valueObject.ObjectVersion;

/** Referencia GCS comprobada; no transporta bytes ni URL de acceso. */
public record ThumbnailOutput(ObjectVersion version, long sizeBytes, int width, int height) {
  public ThumbnailOutput {
    if (version == null
        || sizeBytes < 1
        || sizeBytes > 300_000
        || width < 1
        || width > 256
        || height < 1
        || height > 256) throw new InvalidThumbnail();
  }
}
