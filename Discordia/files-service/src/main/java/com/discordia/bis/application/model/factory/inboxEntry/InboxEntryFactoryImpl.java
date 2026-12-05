package com.discordia.bis.application.model.factory.inboxEntry;

import com.discordia.bis.application.model.valueObject.DeletionRequest;
import com.discordia.bis.application.model.valueObject.InboxEntry;
import com.discordia.bis.application.model.valueObject.InboxState;
import com.discordia.bis.application.policy.MessageIdentityPolicy;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class InboxEntryFactoryImpl implements InboxEntryFactory {
  private String receiptKey(UUID event) {
    return com.discordia.bis.application.model.valueObject.DeletionKeys.receipt(event);
  }

  @Override
  public InboxEntry admittedFromDeletionRequestAndInstant(DeletionRequest request, Instant now) {
    var fingerprint = MessageIdentityPolicy.fingerprint(request.identity());
    var key = receiptKey(request.eventId());
    return InboxEntry.builder()
        .operationKey(key)
        .eventId(request.eventId().toString())
        .payloadHash(fingerprint)
        .state(InboxState.ADMITTED)
        .recordedAt(now)
        .build();
  }
}
