package com.discordia.bis.application.usecase.deletion.completeDeletionReceipts;

import com.discordia.bis.application.port.out.DeletionDeliveryRepository;
import com.discordia.bis.application.port.out.InboxRepository;
import com.discordia.bis.application.query.deletion.getDeletionEventKey.GetDeletionEventKeyHandler;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@RequiredArgsConstructor
@Component
@ConditionalOnProperty(name = "bis.deletion.enabled", havingValue = "true")
public class CompleteDeletionReceiptsUseCaseImpl implements CompleteDeletionReceiptsUseCase {
  private final DeletionDeliveryRepository deletionDeliveryRepository;
  private final InboxRepository inboxRepository;

  private final GetDeletionEventKeyHandler getDeletionEventKeyHandler;

  @Override
  public void handle(UUID deletionId) {
    var keys =
        this.deletionDeliveryRepository.listByDeletionId(deletionId).stream()
            .map(delivery -> this.getDeletionEventKeyHandler.handle(delivery.eventId()))
            .toList();
    this.inboxRepository.markCompletedByKeysIfStateIsAdmitted(keys);
  }
}
