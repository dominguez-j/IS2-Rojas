package com.discordia.bis.application.command.deletion.updateDeletionRequestNo;

import com.discordia.bis.application.model.valueObject.DeletionKeys;
import com.discordia.bis.application.port.out.InboxRepository;
import com.discordia.bis.application.result.CancelPastDeletionRequestResult;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@RequiredArgsConstructor
@Component
@ConditionalOnProperty(name = "bis.deletion.enabled", havingValue = "true")
public class CancelPastDeletionRequestHandlerImpl implements CancelPastDeletionRequestHandler {
  private final InboxRepository inboxRepository;

  @Override
  public CancelPastDeletionRequestResult handle(CancelPastDeletionRequest updateDeletionRequest) {
    if (updateDeletionRequest.request().requestNo() <= updateDeletionRequest.previous()) {
      this.inboxRepository.cancelEntryByKeyOrFail(
          DeletionKeys.receipt(updateDeletionRequest.request().eventId()));
      return new CancelPastDeletionRequestResult(true);
    }
    return new CancelPastDeletionRequestResult(false);
  }
}
