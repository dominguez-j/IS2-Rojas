package com.discordia.bis.application.usecase.messageUpload.replay;

import com.discordia.bis.application.model.valueObject.PendingEvent;
import com.discordia.bis.application.port.out.ConfigVault;
import com.discordia.bis.application.port.out.ContractVault;
import com.discordia.bis.application.port.out.EventPublisher;
import com.discordia.bis.application.port.out.MessageUploadConfirmationEncoder;
import com.discordia.bis.application.port.out.MessageUploadReservationRepository;
import com.discordia.bis.application.port.out.TransactionManager;
import com.discordia.bis.application.usecase.messageUpload.confirm.StageMessageUploadConfirmation;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@ConditionalOnExpression(ConfigVault.ATTACHMENT_REPLAY_ENABLED)
public final class ReplayMessageUploadConfirmationUseCase {
  private final TransactionManager transactions;
  private final MessageUploadReservationRepository reservations;
  private final StageMessageUploadConfirmation confirmations;
  private final EventPublisher publisher;
  private final MessageUploadConfirmationEncoder encoder;

  public void handle(UUID uploadId) {
    boolean closed =
        transactions.transact(
            () ->
                reservations
                    .lockByUploadId(uploadId)
                    .map(
                        reservation -> {
                          if (reservation.closed()) return true;
                          if (reservation.finalization().isPresent())
                            confirmations.reopen(uploadId);
                          return false;
                        })
                    .orElse(false));
    if (closed) {
      publisher.publish(
          new PendingEvent(
              uploadId,
              ContractVault.ATTACHMENT_REPLAY_CLOSED_EVENT,
              ContractVault.ATTACHMENT_CONFIRMATION_EXCHANGE,
              ContractVault.ATTACHMENT_REPLAY_CLOSED_ROUTE,
              encoder.encodeClosed(uploadId)));
    }
  }
}
