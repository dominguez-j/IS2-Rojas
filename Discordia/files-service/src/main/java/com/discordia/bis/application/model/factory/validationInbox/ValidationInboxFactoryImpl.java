package com.discordia.bis.application.model.factory.validationInbox;

import com.discordia.bis.application.model.valueObject.InboxEntry;
import com.discordia.bis.application.model.valueObject.InboxState;
import com.discordia.bis.application.policy.MessageIdentityPolicy;
import com.discordia.bis.application.usecase.validation.validateImage.ValidateImage;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.springframework.stereotype.Component;

@Component
public final class ValidationInboxFactoryImpl implements ValidationInboxFactory {
  @Override
  public InboxEntry create(ValidateImage input, Instant now) {
    return InboxEntry.builder()
        .operationKey(input.operationKey())
        .eventId(input.messageId())
        .payloadHash(MessageIdentityPolicy.fingerprint(input.identity()))
        .state(InboxState.FAILED)
        .recordedAt(now.truncatedTo(ChronoUnit.MICROS))
        .build();
  }
}
