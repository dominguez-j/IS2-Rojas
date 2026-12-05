package com.discordia.bis.application.usecase.messageUpload.cleanup;

import com.discordia.bis.application.port.out.AttachmentCleanupDispatchRepository;
import com.discordia.bis.application.port.out.TransactionManager;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "bis.message-upload.cleanup.enabled", havingValue = "true")
public final class RecoverAttachmentCleanupUseCaseImpl implements RecoverAttachmentCleanupUseCase {
  private static final int RECOVERY_BATCH = 20;
  private final TransactionManager transactions;
  private final AttachmentCleanupDispatchRepository repository;
  private final AttachmentCleanupBatchPublisher publisher;

  @Override
  public void handle() {
    if (!transactions.transact(repository::startRecovery)) return;
    while (!Thread.currentThread().isInterrupted()
        && publisher.dispatchBatch(Optional.empty(), RECOVERY_BATCH)) {
      // Cada tanda libera su transacción antes de publicar.
    }
  }
}
