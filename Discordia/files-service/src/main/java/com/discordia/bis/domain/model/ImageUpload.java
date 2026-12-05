package com.discordia.bis.domain.model;

import com.discordia.bis.domain.exception.InvalidImageDestination;
import com.discordia.bis.domain.model.valueObject.ObjectVersion;
import com.discordia.bis.domain.model.valueObject.UploadKind;
import com.discordia.bis.domain.policy.image.ImagePolicy;
import java.util.UUID;

public record ImageUpload(UUID id, ObjectVersion source) {
  public ImageUpload {
    ImagePolicy.requireUpload(id, source);
  }

  /** Tipo deducido del nombre pendiente; el constructor ya garantizó que pertenece a uno. */
  public UploadKind kind() {
    return UploadKind.ofPendingObject(source.object()).orElseThrow();
  }

  public String destinationObject() {
    return kind().validatedObject(id);
  }

  public void requireDestination(ObjectVersion destination, String bucket) {
    if (destination == null
        || !destination.bucket().equals(bucket)
        || !destination.object().equals(destinationObject())) {
      throw new InvalidImageDestination();
    }
  }
}
