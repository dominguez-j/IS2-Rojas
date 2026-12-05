package com.discordia.user.domain.model;

import static com.discordia.user.AvatarTestFixtures.*;
import static org.assertj.core.api.Assertions.*;

import com.discordia.user.domain.exception.InvalidAvatarValidationException;
import com.discordia.user.domain.model.valueObject.AvatarObject;
import com.discordia.user.domain.model.valueObject.AvatarUploadStatus;
import com.discordia.user.domain.model.valueObject.AvatarValidation;
import com.discordia.user.domain.policy.AvatarUploadPolicy;
import org.junit.jupiter.api.Test;

class AvatarUploadTest {
  @Test
  void validatesPolicyAndPreservesApprovedAvatarWithoutAccountStateRules() {
    assertThatThrownBy(() -> new AvatarUploadPolicy(java.time.Duration.ZERO))
        .isInstanceOf(IllegalArgumentException.class);
    var attempt = upload(1);
    assertThat(attempt.applyImageValidationResult(approved(attempt), true).status())
        .isEqualTo(AvatarUploadStatus.VALID);
  }

  @Test
  void deadlinePermanentlyCancelsAndLateResultIsOnlyAudit() {
    var attempt = upload(1);
    assertThat(attempt.expireIfUnconfirmed(attempt.confirmationDeadline().minusNanos(1)))
        .isSameAs(attempt);
    var expired = attempt.expireIfUnconfirmed(attempt.confirmationDeadline());
    assertThat(expired.status()).isEqualTo(AvatarUploadStatus.EXPIRED);
    assertThat(expired.cancelledAt()).isEqualTo(attempt.confirmationDeadline());
    var late = expired.applyImageValidationResult(approved(attempt), true);
    assertThat(late.status()).isEqualTo(AvatarUploadStatus.EXPIRED);
    assertThat(late.validation()).isNotNull();
    assertThat(late.cancelledAt()).isEqualTo(expired.cancelledAt());
    assertThat(late.expireIfUnconfirmed(attempt.confirmationDeadline())).isSameAs(late);
  }

  @Test
  void classifiesOlderApprovedAndRejectedResults() {
    var attempt = upload(1);
    assertThat(attempt.applyImageValidationResult(approved(attempt), false).status())
        .isEqualTo(AvatarUploadStatus.EXPIRED);
    assertThat(attempt.applyImageValidationResult(rejected(attempt), true).status())
        .isEqualTo(AvatarUploadStatus.REJECTED);
    assertThatThrownBy(attempt::supersede).isInstanceOf(IllegalStateException.class);
  }

  @Test
  void duplicateValidationNeverReactivatesSupersededAvatar() {
    var attempt = upload(1);
    var superseded = attempt.applyImageValidationResult(approved(attempt), true).supersede();
    assertThat(superseded.applyImageValidationResult(approved(attempt), true)).isSameAs(superseded);
    assertThatThrownBy(() -> superseded.applyImageValidationResult(rejected(attempt), true))
        .isInstanceOf(InvalidAvatarValidationException.class);
  }

  @Test
  void acceptsTheTargetBucketProvidedByFilesService() {
    var attempt = upload(1);
    var result = approved(attempt);
    var remoteBucket =
        new AvatarValidation(
            true,
            result.source(),
            new AvatarObject(
                "files-service-validated", result.target().name(), result.target().generation()),
            result.contentType(),
            result.sizeBytes(),
            result.uploadedAt(),
            result.validatedAt(),
            null);
    assertThat(attempt.applyImageValidationResult(remoteBucket, true).status())
        .isEqualTo(AvatarUploadStatus.VALID);
  }

  @Test
  void rejectsDifferentSourceOrDestinationObject() {
    var attempt = upload(1);
    var result = approved(attempt);
    var wrongSource =
        new AvatarValidation(
            true,
            new AvatarObject("other-bucket", attempt.pendingObject(), 10),
            result.target(),
            result.contentType(),
            result.sizeBytes(),
            result.uploadedAt(),
            result.validatedAt(),
            null);
    assertThatThrownBy(() -> attempt.applyImageValidationResult(wrongSource, true))
        .isInstanceOf(InvalidAvatarValidationException.class);
    var wrongTarget =
        new AvatarValidation(
            true,
            result.source(),
            new AvatarObject("discordia-test-validated", "avatars/other", 20),
            result.contentType(),
            result.sizeBytes(),
            result.uploadedAt(),
            result.validatedAt(),
            null);
    assertThatThrownBy(() -> attempt.applyImageValidationResult(wrongTarget, true))
        .isInstanceOf(InvalidAvatarValidationException.class);
  }

  @Test
  void rejectsIncompleteApprovedResultsAndUnsafeReferences() {
    var result = approved(upload(1));
    assertThatThrownBy(
            () ->
                new AvatarValidation(
                    true,
                    result.source(),
                    result.target(),
                    result.contentType(),
                    5_000_001L,
                    result.uploadedAt(),
                    result.validatedAt(),
                    null))
        .isInstanceOf(InvalidAvatarValidationException.class);
    assertThatThrownBy(
            () ->
                new AvatarValidation(
                    false,
                    result.source(),
                    null,
                    null,
                    null,
                    result.uploadedAt(),
                    result.validatedAt(),
                    " "))
        .isInstanceOf(InvalidAvatarValidationException.class);
    assertThatThrownBy(() -> new AvatarObject("bucket", "name", 0))
        .isInstanceOf(InvalidAvatarValidationException.class);
    assertThatThrownBy(() -> new AvatarObject("bucket", "name\0", 1))
        .isInstanceOf(InvalidAvatarValidationException.class);
  }
}
