package com.discordia.bis.application.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.discordia.bis.application.exception.AvatarReservationConflict;
import com.discordia.bis.application.exception.ExpiredAvatarReservation;
import com.discordia.bis.application.exception.InvalidAvatarUrlRequest;
import com.discordia.bis.domain.model.valueObject.UploadKind;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class AvatarUploadReservationTest {
  private static final Instant NOW = Instant.parse("2026-10-03T12:00:00Z");
  private static final String OWNER = "lucia";
  private static final String CONTENT_TYPE = "image/png";

  @Test
  void validatesIdentityContentAndPendingObject() {
    var id = UUID.randomUUID();
    var reservation = reservation(id, OWNER, CONTENT_TYPE, NOW.plusSeconds(300));

    assertThat(reservation.objectKey()).isEqualTo("pending/" + id);
    assertThat(reservation.createdAt()).isEqualTo(NOW);
    assertThatThrownBy(() -> reservation(UUID.randomUUID(), "", CONTENT_TYPE, NOW.plusSeconds(300)))
        .isInstanceOf(InvalidAvatarUrlRequest.class);
    assertThatThrownBy(
            () -> reservation(UUID.randomUUID(), OWNER, "image/gif", NOW.plusSeconds(300)))
        .isInstanceOf(InvalidAvatarUrlRequest.class);
    assertThatThrownBy(
            () ->
                new AvatarUploadReservation(
                    id,
                    OWNER,
                    UUID.randomUUID(),
                    CONTENT_TYPE,
                    "pending/other",
                    NOW.plusSeconds(300),
                    NOW))
        .isInstanceOf(InvalidAvatarUrlRequest.class);
  }

  @Test
  void replayPreservesDetailsAndRejectsChanges() {
    var reservation = reservation(UUID.randomUUID(), OWNER, CONTENT_TYPE, NOW.plusSeconds(300));

    reservation.verifyReplay(OWNER, CONTENT_TYPE, NOW);
    assertThatThrownBy(() -> reservation.verifyReplay("mateo", CONTENT_TYPE, NOW))
        .isInstanceOf(AvatarReservationConflict.class);
    assertThatThrownBy(() -> reservation.verifyReplay(OWNER, "image/jpeg", NOW))
        .isInstanceOf(AvatarReservationConflict.class);
  }

  @Test
  void expiredReservationNeedsANewKey() {
    var reservation = reservation(UUID.randomUUID(), OWNER, CONTENT_TYPE, NOW);

    assertThatThrownBy(() -> reservation.verifyReplay(OWNER, CONTENT_TYPE, NOW))
        .isInstanceOf(ExpiredAvatarReservation.class);
  }

  private static AvatarUploadReservation reservation(
      UUID id, String owner, String contentType, Instant expiresAt) {
    return new AvatarUploadReservation(
        id,
        owner,
        UUID.randomUUID(),
        contentType,
        UploadKind.AVATAR.pendingObject(id),
        expiresAt,
        NOW);
  }
}
