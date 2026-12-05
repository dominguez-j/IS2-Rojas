package com.discordia.bis.application.model;

import static org.assertj.core.api.Assertions.*;

import com.discordia.bis.application.exception.MessageConflict;
import com.discordia.bis.application.model.factory.validationInbox.ValidationInboxFactoryImpl;
import com.discordia.bis.application.model.valueObject.*;
import com.discordia.bis.application.usecase.validation.validateImage.ValidateImage;
import com.discordia.bis.domain.model.ImageUpload;
import com.discordia.bis.domain.model.valueObject.ObjectVersion;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ValidationCoordinationTest {
  private final UUID id = UUID.randomUUID();
  private final Instant now = Instant.parse("2026-10-28T12:00:00.123456789Z");
  private final ValidateImage input =
      new ValidateImage(
          new ImageUpload(id, new ObjectVersion("pending", "pending/" + id, 1)), now, "google-1");
  private final InboxEntry receipt = new ValidationInboxFactoryImpl().create(input, now);

  @Test
  void receiptUsesMicrosecondsAndTerminalStateKeepsItsIdentityChecks() {
    assertThat(receipt.recordedAt()).isEqualTo(Instant.parse("2026-10-28T12:00:00.123456Z"));
    var completed = receipt.completeValidation("{}");
    assertThat(completed.validationProgress(input.identity(), now))
        .isEqualTo(ValidationProgress.TERMINAL);
    assertThatThrownBy(() -> completed.validationProgress("different", now))
        .isInstanceOf(MessageConflict.class);
    assertThat(completed.cancelValidation()).isSameAs(completed);
    assertThat(completed.completeValidation("different-result")).isSameAs(completed);
    assertThat(completed.failValidation(now)).isSameAs(completed);
  }

  @Test
  void failureBackoffPreservesOriginalReceiptAndBecomesTerminalAtFive() {
    var current = receipt;
    for (int attempt = 1; attempt <= 5; attempt++) {
      current = current.failValidation(now);
      assertThat(current.technicalFailures()).isEqualTo(attempt);
      assertThat(current.nextAttemptAt())
          .isEqualTo(receipt.recordedAt().plusSeconds(10L << (attempt - 1)));
      assertThat(current.validationProgress(input.identity(), now))
          .isEqualTo(attempt == 5 ? ValidationProgress.TERMINAL : ValidationProgress.RETRY);
      assertThat(current.eventId()).isEqualTo(input.messageId());
    }
    assertThat(receipt.technicalFailures()).isZero();
    assertThat(current.completeValidation("{}").technicalFailures()).isEqualTo(5);
    assertThat(current.cancelValidation().nextAttemptAt()).isNull();
  }

  @Test
  void cancelledUploadAcceptsLateGenerationOnlyForTheSameKnownObject() {
    var control = new UploadControl(id, "pending", "pending/" + id, 1L, now, now);
    assertThatCode(
            () ->
                control.requireSource(
                    new ImageUpload(id, new ObjectVersion("pending", "pending/" + id, 2))))
        .doesNotThrowAnyException();
    assertThatThrownBy(
            () ->
                control.requireSource(
                    new ImageUpload(id, new ObjectVersion("other-bucket", "pending/" + id, 2))))
        .isInstanceOf(MessageConflict.class);
    var active = new UploadControl(id, "pending", "pending/" + id, 1L, null, now);
    assertThatThrownBy(
            () ->
                active.requireSource(
                    new ImageUpload(id, new ObjectVersion("pending", "pending/" + id, 2))))
        .isInstanceOf(MessageConflict.class);
    assertThatCode(
            () -> new UploadControl(id, null, null, null, now, now).requireSource(input.upload()))
        .doesNotThrowAnyException();
  }

  @Test
  void copiedPromotionRejectsContradictoryVersionsAndNeverReopensCleanedWork() {
    var promotion =
        new Promotion(
            UUID.randomUUID(),
            id,
            "validated",
            "avatars/" + id,
            null,
            PromotionState.UNCERTAIN,
            now,
            null);
    var destination = new ObjectVersion("validated", "avatars/" + id, 2);
    var copied = promotion.recordCopy(destination, false);
    assertThat(copied.state()).isEqualTo(PromotionState.COPIED);
    assertThat(copied.recordCopy(destination, false)).isEqualTo(copied);
    assertThatThrownBy(
            () -> copied.recordCopy(new ObjectVersion("validated", "avatars/" + id, 3), false))
        .isInstanceOf(MessageConflict.class);
    assertThatThrownBy(
            () -> promotion.recordCopy(new ObjectVersion("foreign", "avatars/" + id, 2), false))
        .isInstanceOf(MessageConflict.class);
    var cleaned =
        new Promotion(
            promotion.promotionId(),
            id,
            "validated",
            "avatars/" + id,
            null,
            PromotionState.CLEANED,
            now,
            null);
    assertThat(cleaned.recordCopy(destination, true)).isSameAs(cleaned);
    assertThatThrownBy(() -> cleaned.recordCopy(destination, false))
        .isInstanceOf(MessageConflict.class);
  }
}
