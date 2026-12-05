package com.discordia.bis.application.factory.validation;

import com.discordia.bis.application.exception.InvalidValidationEvent;
import com.discordia.bis.application.model.valueObject.ValidationContract;
import com.discordia.bis.application.model.valueObject.ValidationEvent;
import com.discordia.bis.application.usecase.validation.validateImage.ValidateImage;
import com.discordia.bis.domain.model.ImageValidation;
import com.discordia.bis.domain.model.valueObject.ObjectVersion;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public final class ValidationEventFactoryImpl implements ValidationEventFactory {
  @Override
  public ValidationEvent create(
      ValidateImage command,
      ImageValidation result,
      Optional<ObjectVersion> destination,
      Instant validatedAt) {
    if (command == null
        || result == null
        || destination == null
        || validatedAt == null
        || result.isApproved() != destination.isPresent()) {
      throw new InvalidValidationEvent();
    }
    var source = command.upload().source();
    return ValidationEvent.builder()
        .eventId(UUID.randomUUID())
        .eventType(ValidationContract.of(command.upload().kind()).getEventType())
        .uploadId(command.upload().id())
        .outcome(result.getOutcome())
        .sourceBucket(source.bucket())
        .sourceObject(source.object())
        .sourceGeneration(source.generation())
        .uploadedAt(command.uploadedAt())
        .validatedAt(validatedAt.truncatedTo(ChronoUnit.MICROS))
        .validatedBucket(destination.map(ObjectVersion::bucket))
        .validatedObject(destination.map(ObjectVersion::object))
        .validatedGeneration(destination.map(ObjectVersion::generation))
        .contentType(result.getContentType())
        .sizeBytes(result.getSizeBytes())
        .reason(result.getReason())
        .build();
  }
}
