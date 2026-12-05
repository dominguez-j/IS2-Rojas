package com.discordia.bis.application.usecase.messageUpload.reserve;

import com.discordia.bis.application.exception.PersistenceFailure;
import com.discordia.bis.application.model.MessageUploadReservation;
import com.discordia.bis.application.model.valueObject.MessageUploadDestination;
import com.discordia.bis.application.port.out.ConfigVault;
import com.discordia.bis.application.port.out.MessageUploadReservationRepository;
import com.discordia.bis.application.port.out.TimeProvider;
import com.discordia.bis.application.port.out.TransactionManager;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "bis.tasks.enabled", havingValue = "true")
class ReserveMessageUploadUseCaseImpl implements ReserveMessageUploadUseCase {
  private static final Duration RESERVATION_TTL = Duration.ofMinutes(7);

  private final TransactionManager transactions;
  private final TimeProvider time;
  private final MessageUploadReservationRepository reservations;
  private final ConfigVault config;

  @Override
  public MessageUploadReservation reserve(
      String actorId, UUID idempotencyKey, MessageUploadDestination destination, String filename) {
    return transactions.transact(
        () -> {
          var uploadId = UUID.randomUUID();
          var candidate =
              new MessageUploadReservation(
                  uploadId,
                  actorId,
                  idempotencyKey,
                  destination,
                  filename,
                  destination.objectKey(uploadId),
                  time.now().plus(RESERVATION_TTL));
          reservations.insertIfAbsent(
              candidate,
              config.messageAttachmentCleanupEnabled()
                  ? Optional.of(candidate.cleanupEligibleAt())
                  : Optional.empty());
          var reservation =
              reservations
                  .find(actorId, idempotencyKey)
                  .orElseThrow(
                      () ->
                          new PersistenceFailure(
                              new IllegalStateException(
                                  "Message upload reservation was not found after insert")));
          reservation.verifyReplay(destination, filename, time.now());
          return reservation;
        });
  }
}
