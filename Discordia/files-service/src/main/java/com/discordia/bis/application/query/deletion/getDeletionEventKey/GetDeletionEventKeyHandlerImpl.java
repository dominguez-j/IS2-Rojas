package com.discordia.bis.application.query.deletion.getDeletionEventKey;

import com.discordia.bis.application.model.valueObject.DeletionKeys;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "bis.deletion.enabled", havingValue = "true")
public class GetDeletionEventKeyHandlerImpl implements GetDeletionEventKeyHandler {
  @Override
  public String handle(UUID deletionEventId) {
    return DeletionKeys.receipt(deletionEventId);
  }
}
