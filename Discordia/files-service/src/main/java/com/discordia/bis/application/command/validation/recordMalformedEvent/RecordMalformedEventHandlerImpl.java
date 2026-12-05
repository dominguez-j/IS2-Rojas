package com.discordia.bis.application.command.validation.recordMalformedEvent;

import com.discordia.bis.application.policy.MessageIdentityPolicy;
import com.discordia.bis.application.port.out.InboxRepository;
import com.discordia.bis.application.result.CommandCompletedResult;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@RequiredArgsConstructor
@Component
@ConditionalOnProperty(name = "bis.validation.enabled", havingValue = "true")
public final class RecordMalformedEventHandlerImpl implements RecordMalformedEventHandler {
  private final InboxRepository repository;

  @Override
  public CommandCompletedResult handle(RecordMalformedEvent command) {
    repository.recordMalformed(
        "invalid:pubsub:" + MessageIdentityPolicy.fingerprint(command.messageId()),
        command.messageId(),
        command.fingerprint());
    return new CommandCompletedResult();
  }
}
