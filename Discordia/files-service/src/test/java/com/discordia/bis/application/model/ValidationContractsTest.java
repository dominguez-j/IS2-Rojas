package com.discordia.bis.application.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.discordia.bis.application.exception.InvalidPendingEvent;
import com.discordia.bis.application.exception.InvalidValidationEvent;
import com.discordia.bis.application.factory.validation.ValidationEventFactoryImpl;
import com.discordia.bis.application.model.factory.outboxEntry.OutboxEntryFactoryImpl;
import com.discordia.bis.application.model.valueObject.PendingEvent;
import com.discordia.bis.application.port.out.ContractVault;
import com.discordia.bis.application.usecase.validation.validateImage.ValidateImage;
import com.discordia.bis.domain.model.ImageUpload;
import com.discordia.bis.domain.model.ImageValidation;
import com.discordia.bis.domain.model.valueObject.ObjectVersion;
import com.discordia.bis.domain.model.valueObject.UploadKind;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ValidationContractsTest {
  private final UUID upload = UUID.randomUUID();
  private final Instant timestamp = Instant.parse("2026-10-08T12:00:00.123456789Z");
  private final ValidateImage request =
      new ValidateImage(
          new ImageUpload(
              upload,
              new ObjectVersion(
                  "pending-bucket", new StringBuilder("pending/").append(upload).toString(), 1)),
          timestamp,
          "google-delivery-1");
  private final ValidationEventFactoryImpl factory = new ValidationEventFactoryImpl();

  @Test
  void approvalRequiresADestinationOfTheSameUploadAndUsesPostgresPrecision() {
    var destination =
        new ObjectVersion("validated-bucket", request.upload().destinationObject(), 2);
    var event =
        factory.create(
            request,
            ImageValidation.approved(UploadKind.AVATAR, "image/png", 123),
            Optional.of(destination),
            timestamp);
    assertThat(event.uploadId()).isEqualTo(upload);
    assertThat(event.validatedGeneration()).contains(2L);
    assertThat(event.reason()).isEmpty();
    assertThat(event.uploadedAt()).isEqualTo(Instant.parse("2026-10-08T12:00:00.123456Z"));
    assertThat(event.validatedAt()).isEqualTo(event.uploadedAt());
    assertThatThrownBy(
            () ->
                factory.create(
                    request,
                    ImageValidation.approved(UploadKind.AVATAR, "image/png", 123),
                    Optional.empty(),
                    timestamp))
        .isInstanceOf(InvalidValidationEvent.class);
    var foreign = new ObjectVersion("validated-bucket", "avatars/another-upload", 2);
    assertThatThrownBy(
            () ->
                factory.create(
                    request,
                    ImageValidation.approved(UploadKind.AVATAR, "image/png", 123),
                    Optional.of(foreign),
                    timestamp))
        .isInstanceOf(InvalidValidationEvent.class);
  }

  @Test
  void rejectionHasAReasonAndCannotExposeAnApprovedDestination() {
    var result = ImageValidation.rejected("INVALID_IMAGE_FORMAT", 3);
    var event = factory.create(request, result, Optional.empty(), timestamp);
    assertThat(event.reason()).contains("INVALID_IMAGE_FORMAT");
    assertThat(event.validatedBucket()).isEmpty();
    assertThat(event.validatedObject()).isEmpty();
    assertThat(event.validatedGeneration()).isEmpty();
    assertThatThrownBy(
            () ->
                factory.create(
                    request,
                    result,
                    Optional.of(
                        new ObjectVersion(
                            "validated-bucket", request.upload().destinationObject(), 2)),
                    timestamp))
        .isInstanceOf(InvalidValidationEvent.class);
    var duplicate = new ValidateImage(request.upload(), request.uploadedAt(), "google-delivery-2");
    assertThat(duplicate.operationKey()).isEqualTo(request.operationKey());
    assertThat(duplicate.identity()).isEqualTo(request.identity());
  }

  @Test
  void publisherPayloadLimitIsMeasuredInUtf8Bytes() {
    String atLimit = "é".repeat(32768);
    var event = new PendingEvent(UUID.randomUUID(), "type", "exchange", "routing", atLimit);
    assertThat(event.payload()).isEqualTo(atLimit);
    assertThatThrownBy(
            () ->
                new PendingEvent(
                    UUID.randomUUID(), "type", "exchange", "routing", "é".repeat(32769)))
        .isInstanceOf(InvalidPendingEvent.class);
    assertThatThrownBy(() -> new PendingEvent(UUID.randomUUID(), "type", "", "routing", "{}"))
        .isInstanceOf(InvalidPendingEvent.class);
  }

  @Test
  void emojiResultsUseTheirOwnEventTypeAndQueue() {
    var id = UUID.randomUUID();
    var emoji =
        new ValidateImage(
            new ImageUpload(id, new ObjectVersion("pending-bucket", "pending/emojis/" + id, 1)),
            timestamp,
            "google-delivery-2");
    var event =
        factory.create(
            emoji,
            ImageValidation.approved(UploadKind.EMOJI, "image/gif", 123, true),
            Optional.of(new ObjectVersion("validated-bucket", "emojis/" + id, 2)),
            timestamp);

    assertThat(event.eventType()).isEqualTo(ContractVault.EMOJI_VALIDATION_COMPLETED_EVENT_TYPE);
    assertThat(event.validatedObject()).contains("emojis/" + id);
    var entry =
        new OutboxEntryFactoryImpl()
            .createValidationResult(event.eventId(), "key", event.eventType(), "{}", timestamp);
    assertThat(entry.exchangeName()).isEqualTo(ContractVault.EMOJI_EVENTS_EXCHANGE);
    assertThat(entry.routingKey()).isEqualTo(ContractVault.EMOJI_VALIDATION_COMPLETED_ROUTING_KEY);
    var avatar =
        new OutboxEntryFactoryImpl()
            .createValidationResult(
                event.eventId(),
                "key",
                ContractVault.VALIDATION_COMPLETED_EVENT_TYPE,
                "{}",
                timestamp);
    assertThat(avatar.routingKey()).isEqualTo(ContractVault.VALIDATION_COMPLETED_ROUTING_KEY);
    assertThatThrownBy(
            () ->
                factory.create(
                    emoji,
                    ImageValidation.approved(UploadKind.EMOJI, "image/gif", 123),
                    Optional.of(new ObjectVersion("validated-bucket", "avatars/" + id, 2)),
                    timestamp))
        .isInstanceOf(InvalidValidationEvent.class);
  }
}
