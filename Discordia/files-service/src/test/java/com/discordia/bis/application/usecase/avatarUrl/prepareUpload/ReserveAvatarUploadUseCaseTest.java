package com.discordia.bis.application.usecase.avatarUrl.prepareUpload;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.discordia.bis.application.exception.AvatarReservationConflict;
import com.discordia.bis.application.exception.ExpiredAvatarReservation;
import com.discordia.bis.application.exception.PersistenceFailure;
import com.discordia.bis.application.model.AvatarUploadReservation;
import com.discordia.bis.application.port.out.AvatarUploadReservationRepository;
import com.discordia.bis.application.port.out.TimeProvider;
import com.discordia.bis.domain.model.valueObject.UploadKind;
import com.discordia.bis.support.DirectTransactions;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

class ReserveAvatarUploadUseCaseTest {
  private static final Instant NOW = Instant.parse("2026-10-03T12:00:00Z");
  private static final String OWNER = "lucia";
  private static final String CONTENT_TYPE = "image/png";
  private static final UUID KEY = UUID.randomUUID();

  private final AvatarUploadReservationRepository repository =
      mock(AvatarUploadReservationRepository.class);
  private final TimeProvider time = mock(TimeProvider.class);
  private final AtomicReference<AvatarUploadReservation> stored = new AtomicReference<>();

  @Test
  void createsOneReservationAndReplaysItWithTheSameIdentity() {
    when(time.now()).thenReturn(NOW);
    doAnswer(
            invocation -> {
              stored.compareAndSet(null, invocation.getArgument(0));
              return null;
            })
        .when(repository)
        .insertIfAbsent(any());
    when(repository.find(OWNER, KEY)).thenAnswer(ignored -> Optional.ofNullable(stored.get()));

    var useCase = new ReserveAvatarUploadUseCaseImpl(new DirectTransactions(), time, repository);
    var first = useCase.reserve(OWNER, KEY, CONTENT_TYPE);
    var second = useCase.reserve(OWNER, KEY, CONTENT_TYPE);

    assertThat(first).isEqualTo(second);
    assertThat(first.objectKey()).isEqualTo(UploadKind.AVATAR.pendingObject(first.uploadId()));
    assertThat(first.expiresAt()).isEqualTo(NOW.plus(AvatarUploadReservation.TTL));
    assertThat(first.createdAt()).isEqualTo(NOW);
    assertThat(Duration.between(first.createdAt(), first.expiresAt()))
        .isEqualTo(AvatarUploadReservation.TTL);
  }

  @Test
  void conflictingContentAndExpiredReservationsAreRejected() {
    when(time.now()).thenReturn(NOW);
    var candidate = reservation("image/png", NOW.plusSeconds(300));
    when(repository.find(OWNER, KEY)).thenReturn(Optional.of(candidate));
    var useCase = new ReserveAvatarUploadUseCaseImpl(new DirectTransactions(), time, repository);

    assertThatThrownBy(() -> useCase.reserve(OWNER, KEY, "image/jpeg"))
        .isInstanceOf(AvatarReservationConflict.class);

    when(repository.find(OWNER, KEY)).thenReturn(Optional.of(reservation("image/png", NOW)));
    assertThatThrownBy(() -> useCase.reserve(OWNER, KEY, CONTENT_TYPE))
        .isInstanceOf(ExpiredAvatarReservation.class);
  }

  @Test
  void missingReservationAfterInsertIsATechnicalFailure() {
    when(time.now()).thenReturn(NOW);
    when(repository.find(OWNER, KEY)).thenReturn(Optional.empty());
    var useCase = new ReserveAvatarUploadUseCaseImpl(new DirectTransactions(), time, repository);

    assertThatThrownBy(() -> useCase.reserve(OWNER, KEY, CONTENT_TYPE))
        .isInstanceOf(PersistenceFailure.class);
  }

  private static AvatarUploadReservation reservation(String contentType, Instant expiresAt) {
    var id = UUID.randomUUID();
    return new AvatarUploadReservation(
        id, OWNER, KEY, contentType, UploadKind.AVATAR.pendingObject(id), expiresAt, NOW);
  }
}
