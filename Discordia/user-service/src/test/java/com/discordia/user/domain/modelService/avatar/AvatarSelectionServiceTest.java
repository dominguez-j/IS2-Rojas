package com.discordia.user.domain.modelService.avatar;

import static com.discordia.user.AvatarTestFixtures.*;
import static org.assertj.core.api.Assertions.*;

import com.discordia.user.domain.model.*;
import com.discordia.user.domain.model.valueObject.*;
import java.util.*;
import org.junit.jupiter.api.Test;

class AvatarSelectionServiceTest {
  private final AvatarSelectionService service = new AvatarSelectionServiceImpl();

  @Test
  void onlyNewerApprovalReplacesTheCurrentAvatar() {
    var first = upload(1);
    var current = first.applyImageValidationResult(approved(first), true);
    var next = upload(2);
    var decision =
        service.applyValidationResultAndDetermineCurrentAvatar(
            next, approved(next), Optional.of(current), Optional.empty(), NOW);
    assertThat(decision.uploadAttemptAfterValidation().status())
        .isEqualTo(AvatarUploadStatus.VALID);
    assertThat(decision.previousCurrentAvatarMarkedAsSuperseded())
        .get()
        .extracting(AvatarUpload::statusReason)
        .isEqualTo("SUPERSEDED");
    var older = upload(1);
    var late =
        service.applyValidationResultAndDetermineCurrentAvatar(
            older,
            approved(older),
            Optional.of(decision.uploadAttemptAfterValidation()),
            Optional.empty(),
            NOW);
    assertThat(late.uploadAttemptAfterValidation().statusReason()).isEqualTo("SUPERSEDED");
    assertThat(late.previousCurrentAvatarMarkedAsSuperseded()).isEmpty();
  }

  @Test
  void explicitRemovalCannotBeUndoneByALateApproval() {
    var pending = upload(2);
    var settings = new AvatarSettings(pending.owner(), null, 2);
    var decision =
        service.applyValidationResultAndDetermineCurrentAvatar(
            pending.remove(), approved(pending), Optional.empty(), Optional.of(settings), NOW);
    assertThat(decision.uploadAttemptAfterValidation().statusReason()).isEqualTo("REMOVED");
    assertThat(decision.uploadAttemptAfterValidation().isDiscardedAndRequiresPhysicalDeletion())
        .isTrue();
    assertThat(decision.previousCurrentAvatarMarkedAsSuperseded()).isEmpty();
  }

  @Test
  void timelyApprovalDoesNotDependOnTheAccountLifecycle() {
    var pending = upload(2);
    var decision =
        service.applyValidationResultAndDetermineCurrentAvatar(
            pending, approved(pending), Optional.empty(), Optional.empty(), NOW);
    assertThat(decision.uploadAttemptAfterValidation().status())
        .isEqualTo(AvatarUploadStatus.VALID);
    assertThat(decision.uploadAttemptAfterValidation().statusReason()).isNull();
    assertThat(decision.uploadAttemptAfterValidation().validation().target())
        .isEqualTo(approved(pending).target());
    assertThat(decision.uploadAttemptAfterValidation().isDiscardedAndRequiresPhysicalDeletion())
        .isFalse();
  }

  @Test
  void rejectionDoesNotDisplaceCurrentAndStillRequiresCleanup() {
    var first = upload(1);
    var current = first.applyImageValidationResult(approved(first), true);
    var next = upload(2);
    var decision =
        service.applyValidationResultAndDetermineCurrentAvatar(
            next, rejected(next), Optional.of(current), Optional.empty(), NOW);
    assertThat(decision.uploadAttemptAfterValidation().status())
        .isEqualTo(AvatarUploadStatus.REJECTED);
    assertThat(decision.uploadAttemptAfterValidation().isDiscardedAndRequiresPhysicalDeletion())
        .isTrue();
    assertThat(decision.previousCurrentAvatarMarkedAsSuperseded()).isEmpty();
  }

  @Test
  void duplicateValidationDoesNotCreateAnotherReplacement() {
    var pending = upload(1);
    var current = pending.applyImageValidationResult(approved(pending), true);
    var decision =
        service.applyValidationResultAndDetermineCurrentAvatar(
            current, approved(pending), Optional.of(current), Optional.empty(), NOW);
    assertThat(decision.uploadAttemptAfterValidation()).isSameAs(current);
    assertThat(decision.previousCurrentAvatarMarkedAsSuperseded()).isEmpty();
  }

  @Test
  void timeoutPermanentlyCancelsEvenGenuineDelayedApproval() {
    var pending = upload(1);
    var expired = pending.expireIfUnconfirmed(pending.confirmationDeadline());
    var decision =
        service.applyValidationResultAndDetermineCurrentAvatar(
            expired,
            approved(pending),
            Optional.empty(),
            Optional.empty(),
            pending.confirmationDeadline());
    assertThat(decision.uploadAttemptAfterValidation().status())
        .isEqualTo(AvatarUploadStatus.EXPIRED);
    assertThat(decision.uploadAttemptAfterValidation().statusReason()).isEqualTo("NO_CONFIRMATION");
    assertThat(decision.uploadAttemptAfterValidation().validation()).isEqualTo(approved(pending));
  }
}
