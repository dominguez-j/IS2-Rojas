package com.discordia.bis.application.command.deletion.recordDeletionDelivery;

import com.discordia.bis.application.exception.MessageConflict;
import com.discordia.bis.application.model.factory.deletionDelivery.DeletionDeliveryFactory;
import com.discordia.bis.application.model.factory.inboxEntry.InboxEntryFactory;
import com.discordia.bis.application.model.valueObject.DeletionDeliveryId;
import com.discordia.bis.application.model.valueObject.DeletionKeys;
import com.discordia.bis.application.policy.MessageIdentityPolicy;
import com.discordia.bis.application.port.out.DeletionDeliveryRepository;
import com.discordia.bis.application.port.out.InboxRepository;
import com.discordia.bis.application.port.out.TimeProvider;
import com.discordia.bis.application.result.RecordDeletionDeliveryResult;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@RequiredArgsConstructor
@Component
@ConditionalOnProperty(name = "bis.deletion.enabled", havingValue = "true")
public class RecordDeletionDeliveryHandlerImpl implements RecordDeletionDeliveryHandler {
  private final InboxRepository inboxRepository;
  private final DeletionDeliveryRepository deletionDeliveryRepository;
  private final DeletionDeliveryFactory deletionDeliveryFactory;
  private final InboxEntryFactory inboxEntryFactory;
  private final TimeProvider timeProvider;

  @Override
  public RecordDeletionDeliveryResult handle(RecordDeletionDelivery recordDeletionDelivery) {
    var request = recordDeletionDelivery.request();
    var obligation = recordDeletionDelivery.obligation();
    var fingerprint = MessageIdentityPolicy.fingerprint(request.identity());
    var key = DeletionKeys.receipt(request.eventId());
    var previous = this.inboxRepository.getByKey(key);
    if (previous.isPresent()) {
      if (!previous.orElseThrow().payloadHash().equals(fingerprint)) throw new MessageConflict();
      return new RecordDeletionDeliveryResult(false);
    }
    var id = new DeletionDeliveryId(request.deletionId(), request.requestNo());
    if (this.deletionDeliveryRepository.existsById(id)) throw new MessageConflict();
    this.deletionDeliveryRepository.save(
        deletionDeliveryFactory.fromDeletionRequest(request, obligation));
    inboxRepository.save(
        this.inboxEntryFactory.admittedFromDeletionRequestAndInstant(request, timeProvider.now()));
    return new RecordDeletionDeliveryResult(true);
  }
}
