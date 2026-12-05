package com.discordia.bis.application.usecase.avatarUrl.prepareUpload;

import com.discordia.bis.application.exception.PersistenceFailure;
import com.discordia.bis.application.model.AvatarUploadReservation;
import com.discordia.bis.application.port.out.AvatarUploadReservationRepository;
import com.discordia.bis.application.port.out.TimeProvider;
import com.discordia.bis.application.port.out.TransactionManager;
import com.discordia.bis.domain.model.valueObject.UploadKind;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "bis.avatar-url.enabled", havingValue = "true")
class ReserveAvatarUploadUseCaseImpl implements ReserveAvatarUploadUseCase {
  private final TransactionManager transactions;
  private final TimeProvider time;
  private final AvatarUploadReservationRepository reservations;

  @Override
  public AvatarUploadReservation reserve(String owner, UUID idempotencyKey, String contentType) {
    return transactions.transact(
        () -> {
          var now = time.now();
          var uploadId = UUID.randomUUID();
          var candidate =
              new AvatarUploadReservation(
                  uploadId,
                  owner,
                  idempotencyKey,
                  contentType,
                  UploadKind.AVATAR.pendingObject(uploadId),
                  now.plus(AvatarUploadReservation.TTL),
                  now);
          reservations.insertIfAbsent(candidate);
          var reservation =
              reservations
                  .find(owner, idempotencyKey)
                  .orElseThrow(
                      () ->
                          new PersistenceFailure(
                              new IllegalStateException(
                                  "Avatar upload reservation was not found after insert")));
          reservation.verifyReplay(owner, contentType, time.now());
          return reservation;
        });
  }
}
