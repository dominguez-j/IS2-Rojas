package com.discordia.bis.application.usecase.messageUpload.cleanup;

import com.discordia.bis.application.port.out.AttachmentCleanupDispatchRepository;
import com.discordia.bis.application.port.out.AttachmentCleanupDispatchRepository.Claim;
import com.discordia.bis.application.port.out.AttachmentCleanupSignalPublisher;
import com.discordia.bis.application.port.out.TransactionManager;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "bis.message-upload.cleanup.enabled", havingValue = "true")
final class AttachmentCleanupBatchPublisher {
  private final TransactionManager transactions;
  private final AttachmentCleanupDispatchRepository repository;
  private final AttachmentCleanupSignalPublisher publisher;

  boolean dispatchBatch(Optional<UUID> uploadId, int limit) {
    var claims = transactions.transact(() -> repository.claim(uploadId, limit));
    boolean confirmed = true;
    for (var claim : claims) {
      if (!publish(claim)) confirmed = false;
    }
    return confirmed && claims.size() == limit;
  }

  private boolean publish(Claim claim) {
    try {
      var delay = Duration.between(claim.claimedAt(), claim.eligibleAt());
      publisher.publish(claim.uploadId(), delay.isNegative() ? Duration.ZERO : delay);
      if (transactions.transact(() -> repository.confirm(claim))) {
        log.atInfo()
            .addKeyValue("event.action", "attachment.cleanup.dispatched")
            .addKeyValue("upload_id", claim.uploadId())
            .log("Attachment cleanup signal confirmed");
        return true;
      }
    } catch (RuntimeException failure) {
      log.atWarn()
          .addKeyValue("event.action", "attachment.cleanup.dispatch")
          .addKeyValue("error.code", "ATTACHMENT_CLEANUP_DISPATCH_FAILED")
          .addKeyValue("error.type", failure.getClass().getSimpleName())
          .addKeyValue("upload_id", claim.uploadId())
          .log("Attachment cleanup signal left for recovery");
    }
    return false;
  }
}
