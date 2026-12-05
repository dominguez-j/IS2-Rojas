package com.discordia.bis.application.usecase.messageUpload.prepare;

import com.discordia.bis.application.model.valueObject.MessageUploadDestination;
import com.discordia.bis.application.port.out.AttachmentCleanupDispatch;
import com.discordia.bis.application.port.out.MessageUploadSigner;
import com.discordia.bis.application.result.MessageUploadGrant;
import com.discordia.bis.application.usecase.messageUpload.reserve.ReserveMessageUploadUseCase;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "bis.message-upload.enabled", havingValue = "true")
public class PrepareMessageUploadUseCase {
  private final ReserveMessageUploadUseCase reserve;
  private final MessageUploadSigner signer;
  private final Optional<AttachmentCleanupDispatch> cleanupDispatch;

  public MessageUploadGrant prepare(
      String actorId, UUID idempotencyKey, MessageUploadDestination destination, String filename) {
    var reservation = reserve.reserve(actorId, idempotencyKey, destination, filename);
    cleanupDispatch.ifPresent(dispatch -> dispatch.wake(reservation.uploadId()));
    return signer.sign(reservation);
  }
}
