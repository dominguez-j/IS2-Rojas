package com.discordia.bis.application.model.valueObject;

import com.discordia.bis.application.exception.InvalidValidationEvent;
import com.discordia.bis.application.policy.ValidationEventPolicy;
import com.discordia.bis.domain.model.valueObject.UploadKind;
import com.discordia.bis.domain.model.valueObject.ValidationOutcome;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.UUID;
import lombok.Builder;

@Builder
public record ValidationEvent(
    UUID eventId,
    String eventType,
    UUID uploadId,
    ValidationOutcome outcome,
    String sourceBucket,
    String sourceObject,
    long sourceGeneration,
    Instant uploadedAt,
    Instant validatedAt,
    Optional<String> validatedBucket,
    Optional<String> validatedObject,
    Optional<Long> validatedGeneration,
    Optional<String> contentType,
    long sizeBytes,
    Optional<String> reason) {
  public ValidationEvent {
    ValidationEventPolicy.requireIdentity(
        eventId, eventType, uploadId, sourceBucket, sourceObject, sourceGeneration);
    ValidationEventPolicy.requireResult(
        UploadKind.ofPendingObject(sourceObject).orElseThrow(InvalidValidationEvent::new),
        uploadId,
        outcome,
        validatedBucket,
        validatedObject,
        validatedGeneration,
        contentType,
        sizeBytes,
        reason);
    if (uploadedAt == null || validatedAt == null) throw new InvalidValidationEvent();
    uploadedAt = uploadedAt.truncatedTo(ChronoUnit.MICROS);
    validatedAt = validatedAt.truncatedTo(ChronoUnit.MICROS);
  }
}
