package com.discordia.bis.application.query.deletion.getDeletionPublishKey;

import com.discordia.bis.application.model.valueObject.DeletionKeys;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "bis.deletion.enabled", havingValue = "true")
public class GetDeletionPublishKeyHandlerImpl implements GetDeletionPublishKeyHandler {
  @Override
  public String handle(UUID deletionId) {
    return DeletionKeys.result(deletionId);
  }
}
