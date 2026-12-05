package com.discordia.user.domain.model;

import static com.discordia.user.AvatarTestFixtures.*;
import static org.assertj.core.api.Assertions.*;

import com.discordia.user.domain.exception.InvalidAvatarValidationException;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;

class AvatarDeletionTest {
  private final Duration interval = Duration.ofHours(24);

  private AvatarDeletion deletion() {
    return AvatarDeletion.requested(
        upload(1).expireIfUnconfirmed(upload(1).confirmationDeadline()), NOW, interval);
  }

  @Test
  void canDeleteWithoutAValidationOrGoogleReference() {
    var attempt = upload(1);
    var first = AvatarDeletion.requested(attempt.cancel("REMOVED", NOW), NOW, interval);
    var second =
        AvatarDeletion.requested(
            attempt.applyImageValidationResult(approved(attempt), false), NOW, interval);
    assertThat(first.deletionId()).isEqualTo(second.deletionId());
    assertThat(first.eventId()).isEqualTo(second.eventId());
    assertThat(first.notBefore()).isEqualTo(attempt.urlExpiresAt().plusSeconds(60));
  }

  @Test
  void retriesOnlyAfterPublicationAndDeadline() {
    var first = deletion();
    assertThat(first.retry(first.retryAfter(), null, interval)).isSameAs(first);
    assertThat(first.retry(first.retryAfter().minusNanos(1), NOW, interval)).isSameAs(first);
    var next = first.retry(first.retryAfter(), NOW, interval);
    assertThat(next.deletionId()).isEqualTo(first.deletionId());
    assertThat(next.uploadId()).isEqualTo(first.uploadId());
    assertThat(next.requestNumber()).isEqualTo(2);
    assertThat(next.eventId()).isNotEqualTo(first.eventId());
    assertThat(next.notBefore()).isEqualTo(first.notBefore());
  }

  @Test
  void latePublicationDefersTheBusinessRetry() {
    var first = deletion();
    var published = first.retryAfter().minusSeconds(60);
    var next = first.retry(first.retryAfter(), published, interval);
    assertThat(next.requestNumber()).isEqualTo(first.requestNumber());
    assertThat(next.retryAfter()).isEqualTo(published.plus(interval));
  }

  @Test
  void olderConfirmationCompletesWithoutReopening() {
    var first = deletion();
    var next = first.retry(first.retryAfter(), NOW, interval);
    var done = next.complete(first.uploadId(), 1, first.notBefore(), next.retryAfter());
    assertThat(done.completedAt()).isEqualTo(first.notBefore());
    assertThat(done.retry(done.retryAfter(), NOW, interval)).isSameAs(done);
    assertThat(done.complete(first.uploadId(), 2, first.notBefore(), next.retryAfter()))
        .isSameAs(done);
  }

  @Test
  void rejectsUnknownUploadFutureRequestAndInvalidTimes() {
    var first = deletion();
    assertThatThrownBy(
            () -> first.complete(UUID.randomUUID(), 1, first.notBefore(), first.retryAfter()))
        .isInstanceOf(InvalidAvatarValidationException.class);
    assertThatThrownBy(
            () -> first.complete(first.uploadId(), 2, first.notBefore(), first.retryAfter()))
        .isInstanceOf(InvalidAvatarValidationException.class);
    assertThatThrownBy(
            () ->
                first.complete(
                    first.uploadId(), 1, first.notBefore().minusSeconds(1), first.retryAfter()))
        .isInstanceOf(InvalidAvatarValidationException.class);
    assertThatThrownBy(
            () ->
                first.complete(
                    first.uploadId(), 1, first.retryAfter().plusSeconds(1), first.retryAfter()))
        .isInstanceOf(InvalidAvatarValidationException.class);
    assertThatThrownBy(
            () ->
                new AvatarDeletion(
                    first.deletionId(),
                    first.uploadId(),
                    first.reason(),
                    first.notBefore(),
                    0,
                    first.eventId(),
                    first.retryAfter(),
                    null))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
