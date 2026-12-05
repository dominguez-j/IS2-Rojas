package com.discordia.user.domain.policy.avatar;

import static org.assertj.core.api.Assertions.*;

import com.discordia.user.domain.exception.InvalidAvatarValidationException;
import com.discordia.user.domain.model.valueObject.AvatarUploadStatus;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.*;

class AvatarParameterPoliciesTest {
  private static final Instant NOW = Instant.parse("2026-10-04T12:00:00Z");
  private static final UUID UPLOAD = UUID.fromString("9c7a6b5d-4936-4a28-9e39-0519a6d2b42a");

  @ParameterizedTest
  @NullAndEmptySource
  @ValueSource(strings = {" ", "name\0"})
  void rejectsUnsafeBucketAndObjectNames(String value) {
    assertThatThrownBy(() -> AvatarBucketNamePolicy.run(value))
        .isInstanceOf(InvalidAvatarValidationException.class);
    assertThatThrownBy(() -> AvatarObjectNamePolicy.run(value))
        .isInstanceOf(InvalidAvatarValidationException.class);
  }

  @Test
  void acceptsStorageLimitsAndRejectsValuesJustOutsideThem() {
    AvatarBucketNamePolicy.run("a".repeat(222));
    AvatarObjectNamePolicy.run("a".repeat(1024));
    AvatarGenerationPolicy.run(1);
    AvatarGenerationPolicy.run(Long.MAX_VALUE);
    assertThatThrownBy(() -> AvatarBucketNamePolicy.run("a".repeat(223)))
        .isInstanceOf(InvalidAvatarValidationException.class);
    assertThatThrownBy(() -> AvatarObjectNamePolicy.run("a".repeat(1025)))
        .isInstanceOf(InvalidAvatarValidationException.class);
  }

  @ParameterizedTest
  @ValueSource(longs = {0, -1})
  void rejectsNonPositiveGenerationAndRequestSequence(long value) {
    assertThatThrownBy(() -> AvatarGenerationPolicy.run(value))
        .isInstanceOf(InvalidAvatarValidationException.class);
    assertThatThrownBy(() -> AvatarRequestSequencePolicy.run(value))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void requiresEveryInitialParameter() {
    AvatarRequiredParametersPolicy.run(UPLOAD, NOW);
    assertThatThrownBy(() -> AvatarRequiredParametersPolicy.run(UPLOAD, null))
        .isInstanceOf(NullPointerException.class);
    assertThatThrownBy(() -> AvatarRequiredParametersPolicy.run((Object[]) null))
        .isInstanceOf(NullPointerException.class);
    AvatarRequestSequencePolicy.run(1);
  }

  @Test
  void pendingObjectMustBelongToTheAttempt() {
    AvatarPendingLocationPolicy.run("pending-bucket", "pending/" + UPLOAD, UPLOAD);
    assertThatThrownBy(() -> AvatarPendingLocationPolicy.run("bucket", "pending/other", UPLOAD))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> AvatarPendingLocationPolicy.run("bucket", null, UPLOAD))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @ParameterizedTest
  @NullAndEmptySource
  @ValueSource(strings = " ")
  void requiresPendingBucket(String value) {
    assertThatThrownBy(() -> AvatarPendingLocationPolicy.run(value, "pending/" + UPLOAD, UPLOAD))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void uploadDatesMustIncreaseStrictly() {
    AvatarUploadDatesPolicy.run(NOW, NOW.plusSeconds(300), NOW.plusSeconds(600));
    assertThatThrownBy(() -> AvatarUploadDatesPolicy.run(NOW, NOW, NOW.plusSeconds(1)))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> AvatarUploadDatesPolicy.run(NOW, NOW.plusSeconds(1), NOW))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> AvatarUploadDatesPolicy.run(null, NOW, NOW.plusSeconds(1)))
        .isInstanceOf(NullPointerException.class);
  }

  @Test
  void onlyValidInitialStatusRequiresApproval() {
    AvatarInitialStatusPolicy.run(AvatarUploadStatus.UNCONFIRMED, null);
    AvatarInitialStatusPolicy.run(AvatarUploadStatus.VALID, true);
    assertThatThrownBy(() -> AvatarInitialStatusPolicy.run(AvatarUploadStatus.VALID, null))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> AvatarInitialStatusPolicy.run(AvatarUploadStatus.VALID, false))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> AvatarInitialStatusPolicy.run(null, true))
        .isInstanceOf(NullPointerException.class);
  }

  @Test
  void validationNeedsASourceAndOrderedTimestamps() {
    AvatarValidationDatesPolicy.run(true, NOW, NOW);
    assertThatThrownBy(() -> AvatarValidationDatesPolicy.run(false, NOW, NOW))
        .isInstanceOf(InvalidAvatarValidationException.class);
    assertThatThrownBy(() -> AvatarValidationDatesPolicy.run(true, null, NOW))
        .isInstanceOf(InvalidAvatarValidationException.class);
    assertThatThrownBy(() -> AvatarValidationDatesPolicy.run(true, NOW, null))
        .isInstanceOf(InvalidAvatarValidationException.class);
    assertThatThrownBy(() -> AvatarValidationDatesPolicy.run(true, NOW, NOW.minusNanos(1)))
        .isInstanceOf(InvalidAvatarValidationException.class);
  }

  @ParameterizedTest
  @NullSource
  @ValueSource(longs = {-1, 0, 5_000_001})
  void rejectsApprovedImageSizesOutsideLimits(Long size) {
    assertThatThrownBy(() -> AvatarApprovedImagePolicy.run(true, true, true, size))
        .isInstanceOf(InvalidAvatarValidationException.class);
  }

  @Test
  void approvalRequiresDestinationAndContentType() {
    AvatarApprovedImagePolicy.run(true, true, true, 1L);
    AvatarApprovedImagePolicy.run(true, true, true, 5_000_000L);
    AvatarApprovedImagePolicy.run(false, false, false, null);
    assertThatThrownBy(() -> AvatarApprovedImagePolicy.run(true, false, true, 1L))
        .isInstanceOf(InvalidAvatarValidationException.class);
    assertThatThrownBy(() -> AvatarApprovedImagePolicy.run(true, true, false, 1L))
        .isInstanceOf(InvalidAvatarValidationException.class);
  }

  @ParameterizedTest
  @NullAndEmptySource
  @ValueSource(strings = {" ", "reason\0"})
  void rejectionRequiresASafeReason(String reason) {
    assertThatThrownBy(() -> AvatarRejectionPolicy.run(false, false, reason))
        .isInstanceOf(InvalidAvatarValidationException.class);
  }

  @Test
  void rejectionHasNoDestinationAndCapsItsReason() {
    AvatarRejectionPolicy.run(false, false, "a".repeat(200));
    AvatarRejectionPolicy.run(true, true, null);
    assertThatThrownBy(() -> AvatarRejectionPolicy.run(false, true, "INVALID_IMAGE"))
        .isInstanceOf(InvalidAvatarValidationException.class);
    assertThatThrownBy(() -> AvatarRejectionPolicy.run(false, false, "a".repeat(201)))
        .isInstanceOf(InvalidAvatarValidationException.class);
  }

  @Test
  void workflowRequiresPositiveGrace() {
    AvatarWorkflowParametersPolicy.run(Duration.ofHours(24));
    for (Duration grace : new Duration[] {null, Duration.ZERO, Duration.ofSeconds(-1)}) {
      assertThatThrownBy(() -> AvatarWorkflowParametersPolicy.run(grace))
          .isInstanceOf(IllegalArgumentException.class);
    }
  }
}
