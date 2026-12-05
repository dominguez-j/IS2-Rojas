package com.discordia.bis.application.usecase.messageUpload.cleanup;

import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "bis.message-upload.cleanup.enabled", havingValue = "true")
public final class DispatchAttachmentCleanupUseCaseImpl
    implements DispatchAttachmentCleanupUseCase {
  private final AttachmentCleanupBatchPublisher publisher;

  @Override
  public void handle(UUID uploadId) {
    publisher.dispatchBatch(Optional.of(uploadId), 1);
  }
}
