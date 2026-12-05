package com.discordia.bis.application.usecase.messageUpload.readStatus;

import com.discordia.bis.application.model.valueObject.MessageUploadStatus;
import com.discordia.bis.application.port.out.MessageUploadReservationRepository;
import com.discordia.bis.application.port.out.TransactionManager;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "bis.message-upload.enabled", havingValue = "true")
public final class ReadMessageUploadStatusUseCase {
  private final MessageUploadReservationRepository reservations;
  private final TransactionManager transactions;

  public Optional<MessageUploadStatus> handle(UUID uploadId, String actorId) {
    return transactions.transact(
        () ->
            reservations
                .findOwned(uploadId, actorId)
                .map(
                    attempt -> {
                      if (attempt.closed()) return MessageUploadStatus.CLOSED;
                      return attempt.finalization().isPresent()
                          ? MessageUploadStatus.CONFIRMED
                          : MessageUploadStatus.PENDING;
                    }));
  }
}
