package com.discordia.user.application.command.processavatarthumbnail;

import com.discordia.user.application.service.avatar.AvatarThumbnailRefresh;
import com.discordia.user.domain.exception.InvalidAvatarThumbnailException;
import com.discordia.user.domain.model.AvatarThumbnail;
import com.discordia.user.domain.model.AvatarUpload;
import com.discordia.user.domain.model.valueObject.AvatarThumbnailResult;
import com.discordia.user.domain.model.valueObject.AvatarThumbnailStatus;
import com.discordia.user.domain.model.valueObject.AvatarUploadStatus;
import com.discordia.user.domain.port.out.AvatarThumbnailInboxPort;
import com.discordia.user.domain.port.out.AvatarThumbnailRepositoryPort;
import com.discordia.user.domain.port.out.AvatarUploadRepositoryPort;
import java.time.Clock;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Registra el resultado terminal de miniatura. La aprobación del original sigue siendo la única
 * condición para servirla; una confirmación tardía se conserva invalidada para auditoría.
 */
@Service
@RequiredArgsConstructor
public class ProcessAvatarThumbnailCommandHandlerImpl
    implements ProcessAvatarThumbnailCommandHandler {
  private static final Logger LOG =
      LoggerFactory.getLogger(ProcessAvatarThumbnailCommandHandlerImpl.class);

  private final AvatarUploadRepositoryPort uploads;
  private final AvatarThumbnailRepositoryPort thumbnails;
  private final AvatarThumbnailInboxPort inbox;
  private final Clock clock;
  private final AvatarThumbnailRefresh refresh;

  @Override
  @Transactional
  public void handle(ProcessAvatarThumbnailCommand command) {
    var owner =
        uploads
            .findOwner(command.uploadId())
            .orElseThrow(() -> new InvalidAvatarThumbnailException("Unknown avatar upload"));
    uploads.lockOwner(owner);

    var receipt = inbox.findProcessedUpload(command.eventId());
    if (receipt.isPresent()) {
      if (!receipt.get().equals(command.uploadId()))
        throw new InvalidAvatarThumbnailException("Event ID reused for another upload");
      LOG.info(
          "Discarding duplicate avatar thumbnail event eventId={} uploadId={}",
          command.eventId(),
          command.uploadId());
      return;
    }

    AvatarUpload upload =
        uploads
            .findById(command.uploadId())
            .orElseThrow(() -> new InvalidAvatarThumbnailException("Unknown avatar upload"));
    Instant processedAt = clock.instant();
    AvatarThumbnail incoming = terminal(command, upload, processedAt);

    var existing = thumbnails.findById(command.uploadId());
    if (existing.isPresent()) {
      if (!existing.get().hasSameTerminalResult(incoming)) {
        LOG.warn(
            "Inconsistent avatar thumbnail event eventId={} uploadId={}",
            command.eventId(),
            command.uploadId());
        throw new InvalidAvatarThumbnailException("Conflicting avatar thumbnail result");
      }
      inbox.recordProcessed(command.eventId(), command.uploadId(), processedAt);
      LOG.info(
          "Discarding duplicate avatar thumbnail event eventId={} uploadId={}",
          command.eventId(),
          command.uploadId());
      return;
    }

    thumbnails.save(incoming);
    inbox.recordProcessed(command.eventId(), command.uploadId(), processedAt);
    refresh.whenAvailable(upload, incoming);
    if (incoming.status() == AvatarThumbnailStatus.INVALIDATED) {
      LOG.info(
          "Stored invalidated avatar thumbnail eventId={} uploadId={}",
          command.eventId(),
          command.uploadId());
    } else {
      LOG.info(
          "Stored avatar thumbnail eventId={} uploadId={} status={}",
          command.eventId(),
          command.uploadId(),
          incoming.status());
    }
  }

  private static AvatarThumbnail terminal(
      ProcessAvatarThumbnailCommand command, AvatarUpload upload, Instant processedAt) {
    AvatarThumbnailResult result = command.result();
    AvatarThumbnail terminal =
        result.available()
            ? AvatarThumbnail.available(
                command.uploadId(),
                result.output(),
                result.contentType(),
                result.sizeBytes(),
                result.width(),
                result.height(),
                command.completedAt())
            : AvatarThumbnail.failed(
                command.uploadId(), result.failureReason(), command.completedAt());
    boolean originalStillActive =
        upload.status() == AvatarUploadStatus.VALID
            || upload.status() == AvatarUploadStatus.UNCONFIRMED;
    return originalStillActive ? terminal : terminal.invalidate(processedAt);
  }
}
