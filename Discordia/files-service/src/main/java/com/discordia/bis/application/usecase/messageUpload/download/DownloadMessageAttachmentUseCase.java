package com.discordia.bis.application.usecase.messageUpload.download;

import com.discordia.bis.application.exception.AttachmentDownloadRejected;
import com.discordia.bis.application.exception.AttachmentDownloadRejected.Reason;
import com.discordia.bis.application.model.MessageUploadReservation;
import com.discordia.bis.application.port.out.MessageAttachmentAuthorities;
import com.discordia.bis.application.port.out.MessageAttachmentDownloadSigner;
import com.discordia.bis.application.port.out.MessageUploadReservationRepository;
import com.discordia.bis.application.port.out.TransactionManager;
import java.net.URI;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "bis.message-upload.download.enabled", havingValue = "true")
public final class DownloadMessageAttachmentUseCase {
  public static final int VALIDITY_SECONDS = 300;
  private final TransactionManager transactions;
  private final MessageUploadReservationRepository reservations;
  private final MessageAttachmentAuthorities authorities;
  private final MessageAttachmentDownloadSigner signer;

  public URI handle(UUID uploadId, String actor) {
    var reservation = currentUpload(uploadId);
    var target = reservation.destination();
    boolean channel = target.serverId().isPresent();
    if (channel) {
      authorizeChannel(actor, target.serverId().orElseThrow(), target.scopeId(), uploadId);
    } else if (!authorities.canReadDirectAttachment(actor, target.scopeId(), uploadId)) {
      throw new AttachmentDownloadRejected(Reason.NOT_FOUND);
    }
    var object =
        reservation
            .finalization()
            .orElseThrow(() -> new AttachmentDownloadRejected(Reason.UPLOAD_PENDING))
            .object();
    return signer.sign(object, reservation.filename());
  }

  private void authorizeChannel(String actor, UUID serverId, UUID channelId, UUID uploadId) {
    if (!authorities.canRead(actor, serverId, channelId)) {
      throw new AttachmentDownloadRejected(Reason.FORBIDDEN);
    }
    if (!authorities.linked(uploadId, channelId)) {
      throw new AttachmentDownloadRejected(Reason.NOT_FOUND);
    }
  }

  private MessageUploadReservation currentUpload(UUID uploadId) {
    return transactions.transact(
        () ->
            reservations
                .findByUploadId(uploadId)
                .filter(reservation -> !reservation.closed())
                .orElseThrow(() -> new AttachmentDownloadRejected(Reason.NOT_FOUND)));
  }
}
