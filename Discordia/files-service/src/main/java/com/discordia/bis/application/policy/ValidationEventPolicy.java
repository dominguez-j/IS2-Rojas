package com.discordia.bis.application.policy;

import com.discordia.bis.application.exception.InvalidValidationEvent;
import com.discordia.bis.application.model.valueObject.ValidationContract;
import com.discordia.bis.domain.model.ImageUpload;
import com.discordia.bis.domain.model.valueObject.ObjectVersion;
import com.discordia.bis.domain.model.valueObject.UploadKind;
import com.discordia.bis.domain.model.valueObject.ValidationOutcome;
import com.discordia.bis.domain.policy.image.ImagePolicy;
import java.util.Optional;
import java.util.UUID;

public final class ValidationEventPolicy {
  private ValidationEventPolicy() {}

  public static void requireIdentity(
      UUID eventId, String type, UUID uploadId, String bucket, String object, long generation) {
    if (eventId == null) throw new InvalidValidationEvent();
    var upload = new ImageUpload(uploadId, new ObjectVersion(bucket, object, generation));
    if (!ValidationContract.of(upload.kind()).getEventType().equals(type))
      throw new InvalidValidationEvent();
  }

  public static void requireResult(
      UploadKind kind,
      UUID uploadId,
      ValidationOutcome outcome,
      Optional<String> bucket,
      Optional<String> object,
      Optional<Long> generation,
      Optional<String> mime,
      long size,
      Optional<String> reason) {
    if (outcome == null
        || bucket == null
        || object == null
        || generation == null
        || mime == null
        || reason == null) throw new InvalidValidationEvent();
    switch (outcome) {
      case APPROVED -> {
        ImagePolicy.requireApproved(kind, mime.orElseThrow(InvalidValidationEvent::new), size);
        String expectedObject = kind.validatedObject(uploadId);
        if (reason.isPresent()
            || generation.filter(value -> value > 0).isEmpty()
            || bucket.filter(value -> !value.isBlank()).isEmpty()
            || object.filter(expectedObject::equals).isEmpty()) throw new InvalidValidationEvent();
      }
      case REJECTED -> {
        if (reason.filter(value -> !value.isBlank() && value.length() <= 200).isEmpty()
            || size < 0
            || bucket.isPresent()
            || object.isPresent()
            || generation.isPresent()) throw new InvalidValidationEvent();
      }
    }
  }
}
